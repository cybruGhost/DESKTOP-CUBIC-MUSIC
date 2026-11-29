package app.it.fast4x.rimusic.ui.desktop

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.awt.Desktop
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal sealed interface CubicDesktopUpdateStatus {
    data object Checking : CubicDesktopUpdateStatus
    data object NoRelease : CubicDesktopUpdateStatus
    data class UpToDate(val latest: String, val installedIsNewer: Boolean = false) : CubicDesktopUpdateStatus
    data class Available(val latest: String, val downloadUrl: String, val assetName: String, val sha256: String?) : CubicDesktopUpdateStatus
    data class Downloading(val latest: String) : CubicDesktopUpdateStatus
    data class InstallStarted(val latest: String) : CubicDesktopUpdateStatus
    data class UnknownVersion(val latest: String) : CubicDesktopUpdateStatus
    data class Error(val message: String) : CubicDesktopUpdateStatus
}

/** Checks the small JSON manifest published with each desktop GitHub release. */
internal object CubicDesktopUpdates {
    const val releasesUrl = "https://github.com/cybruGhost/DESKTOP-CUBIC-MUSIC/releases"
    private const val manifestUrl = "https://github.com/cybruGhost/DESKTOP-CUBIC-MUSIC/releases/latest/download/update.json"
    private const val repoPath = "/cybruGhost/DESKTOP-CUBIC-MUSIC/releases/download/"
    val installedVersion: String = System.getProperty("cubic.desktop.version")
        ?.takeIf(String::isNotBlank) ?: "3.0.2"

    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()
    private val downloadClient = client.newBuilder()
        .readTimeout(90, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.MINUTES)
        .build()

    suspend fun check(): CubicDesktopUpdateStatus = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(manifestUrl)
                .header("Accept", "application/json")
                .header("User-Agent", "CubicMusic-Desktop/$installedVersion")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 404) return@withContext CubicDesktopUpdateStatus.NoRelease
                if (!response.isSuccessful) return@withContext CubicDesktopUpdateStatus.Error("Update feed returned HTTP ${response.code}.")
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return@withContext CubicDesktopUpdateStatus.Error("The update feed was empty.")
                val manifest = json.parseToJsonElement(body).jsonObject
                if (manifest["schemaVersion"]?.jsonPrimitive?.contentOrNull != "1") {
                    return@withContext CubicDesktopUpdateStatus.Error("This update feed version is not supported.")
                }
                val version = manifest["version"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf(String::isNotBlank)
                    ?: return@withContext CubicDesktopUpdateStatus.Error("The update feed has no version.")
                val comparison = compareVersions(version, installedVersion)
                when {
                    comparison == null -> CubicDesktopUpdateStatus.UnknownVersion(version)
                    comparison <= 0 -> CubicDesktopUpdateStatus.UpToDate(version, installedIsNewer = comparison < 0)
                    else -> {
                        val asset = chooseAsset(manifest)
                            ?: return@withContext CubicDesktopUpdateStatus.Error("No update package is available for this operating system.")
                        CubicDesktopUpdateStatus.Available(version, asset.url, asset.name, asset.sha256)
                    }
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            CubicDesktopUpdateStatus.Error("Couldn't check for updates. Check your connection and try again.")
        }
    }

    suspend fun downloadAndInstall(update: CubicDesktopUpdateStatus.Available): CubicDesktopUpdateStatus = withContext(Dispatchers.IO) {
        val temporary = File(updateDirectory(), "${update.assetName}.part")
        val target = File(updateDirectory(), update.assetName)
        try {
            val request = Request.Builder()
                .url(update.downloadUrl)
                .header("User-Agent", "CubicMusic-Desktop/$installedVersion")
                .get()
                .build()
            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext CubicDesktopUpdateStatus.Error("Update download returned HTTP ${response.code}.")
                val body = response.body ?: return@withContext CubicDesktopUpdateStatus.Error("The update package was empty.")
                val digest = MessageDigest.getInstance("SHA-256")
                var copied = 0L
                body.byteStream().use { input ->
                    FileOutputStream(temporary).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            copied += count
                        }
                    }
                }
                if (copied == 0L) return@withContext CubicDesktopUpdateStatus.Error("The update package was empty.")
                val expected = update.sha256?.lowercase()?.removePrefix("sha256:")
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (expected != null && expected != actual) {
                    temporary.delete()
                    return@withContext CubicDesktopUpdateStatus.Error("The update package checksum did not match. The file was discarded.")
                }
            }
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            launchInstallerOrUpdater(target)
            CubicDesktopUpdateStatus.InstallStarted(update.latest)
        } catch (error: CancellationException) {
            temporary.delete()
            throw error
        } catch (error: Exception) {
            temporary.delete()
            CubicDesktopUpdateStatus.Error(error.message?.takeIf(String::isNotBlank) ?: "Could not prepare the update.")
        }
    }

    private data class UpdateAsset(val name: String, val url: String, val sha256: String?, val kind: String)

    private fun chooseAsset(manifest: kotlinx.serialization.json.JsonObject): UpdateAsset? {
        val os = System.getProperty("os.name").lowercase()
        val kindOrder = when {
            os.contains("win") -> if (portableInstallRoot()?.canWrite() == true) listOf("portable", "exe", "msi") else listOf("exe", "msi", "portable")
            os.contains("linux") -> if (portableInstallRoot()?.canWrite() == true) listOf("portable", "deb", "rpm") else listOf("deb", "rpm", "portable")
            else -> return null
        }
        val platform = if (os.contains("win")) "windows-x64" else "linux-x64"
        val assets = manifest["assets"]?.jsonObject?.get(platform)?.jsonArray ?: return null
        val entries = assets.mapNotNull { value ->
            val item = value.jsonObject
            val kind = item["kind"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val name = item["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val url = item["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val parsed = url.toHttpUrlOrNull() ?: return@mapNotNull null
            if (parsed.host != "github.com" || !parsed.encodedPath.startsWith(repoPath)) return@mapNotNull null
            UpdateAsset(name, url, item["sha256"]?.jsonPrimitive?.contentOrNull, kind)
        }
        return kindOrder.firstNotNullOfOrNull { preferred ->
            val extension = when (preferred) {
                "portable" -> if (platform == "windows-x64") ".zip" else ".tar.gz"
                "exe" -> ".exe"
                "msi" -> ".msi"
                "deb" -> ".deb"
                "rpm" -> ".rpm"
                else -> return@firstNotNullOfOrNull null
            }
            entries.firstOrNull { it.kind == preferred && it.name.endsWith(extension, ignoreCase = true) }
                ?: entries.firstOrNull { it.kind == preferred }
                ?: entries.firstOrNull { it.name.endsWith(extension, ignoreCase = true) }
        }
    }

    private fun updateDirectory() = File(System.getProperty("user.home"), ".cache/CubicMusic/updates").apply { mkdirs() }

    private fun portableInstallRoot(): File? {
        val packagePath = System.getProperty("jpackage.app-path")?.takeIf(String::isNotBlank)?.let(::File)
        val javaHome = File(System.getProperty("java.home"))
        val candidates = listOfNotNull(
            packagePath?.parentFile?.parentFile,
            javaHome.parentFile?.parentFile,
            javaHome.parentFile
        )
        return candidates.firstOrNull { root ->
            File(root, "bin/CubicMusic").isFile || File(root, "bin/CubicMusic.exe").isFile
        }
    }

    private fun launchInstallerOrUpdater(packageFile: File) {
        val os = System.getProperty("os.name").lowercase()
        val installRoot = portableInstallRoot()
        when {
            os.contains("linux") && packageFile.name.endsWith(".tar.gz") && installRoot?.canWrite() == true ->
                launchLinuxPortableUpdater(packageFile, installRoot)
            os.contains("win") && packageFile.name.endsWith(".zip") && installRoot?.canWrite() == true ->
                launchWindowsPortableUpdater(packageFile, installRoot)
            Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN) -> Desktop.getDesktop().open(packageFile)
            os.contains("linux") -> ProcessBuilder("xdg-open", packageFile.absolutePath).start()
            os.contains("win") && packageFile.name.endsWith(".msi") -> ProcessBuilder("msiexec.exe", "/i", packageFile.absolutePath).start()
            else -> throw IllegalStateException("No installer opener is available. The package was saved to ${packageFile.absolutePath}.")
        }
    }

    private fun launchLinuxPortableUpdater(archive: File, installRoot: File) {
        val script = File(updateDirectory(), "install-update.sh")
        val pid = ProcessHandle.current().pid()
        script.writeText(
            """#!/bin/sh
set -eu
ROOT='${shellQuote(installRoot.absolutePath)}'
ARCHIVE='${shellQuote(archive.absolutePath)}'
PID='$pid'
STAGE="${'$'}(mktemp -d "${'$'}{TMPDIR:-/tmp}/cubic-update.XXXXXX")"
trap 'rm -rf "${'$'}STAGE"' EXIT
tar -xzf "${'$'}ARCHIVE" -C "${'$'}STAGE"
NEW="${'$'}STAGE/CubicMusic"
[ -x "${'$'}NEW/bin/CubicMusic" ] || { echo 'Update archive is invalid'; exit 1; }
while kill -0 "${'$'}PID" 2>/dev/null; do sleep 1; done
cp -a "${'$'}NEW/." "${'$'}ROOT/"
"${'$'}ROOT/bin/CubicMusic" >/dev/null 2>&1 &
""".trimIndent()
        )
        script.setExecutable(true)
        ProcessBuilder("sh", script.absolutePath).start()
        ProcessHandle.current().destroy()
    }

    private fun launchWindowsPortableUpdater(archive: File, installRoot: File) {
        val script = File(updateDirectory(), "install-update.ps1")
        val executable = System.getProperty("jpackage.app-path")
            ?.takeIf(String::isNotBlank)
            ?: File(installRoot, "bin/CubicMusic.exe").absolutePath
        val processId = ProcessHandle.current().pid()
        script.writeText(
            """${'$'}ErrorActionPreference = 'Stop'
${'$'}root = '${powershellQuote(installRoot.absolutePath)}'
${'$'}archive = '${powershellQuote(archive.absolutePath)}'
${'$'}exe = '${powershellQuote(executable)}'
${'$'}pidToWait = $processId
${'$'}stage = Join-Path ${'$'}env:TEMP ('cubic-update-' + [guid]::NewGuid().ToString())
New-Item -ItemType Directory -Path ${'$'}stage | Out-Null
Expand-Archive -LiteralPath ${'$'}archive -DestinationPath ${'$'}stage -Force
${'$'}newRoot = Join-Path ${'$'}stage 'CubicMusic'
while (Get-Process -Id ${'$'}pidToWait -ErrorAction SilentlyContinue) { Start-Sleep -Seconds 1 }
Copy-Item -Path (Join-Path ${'$'}newRoot '*') -Destination ${'$'}root -Recurse -Force
Start-Process -FilePath ${'$'}exe
Remove-Item -LiteralPath ${'$'}stage -Recurse -Force
""".trimIndent()
        )
        ProcessBuilder("powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", script.absolutePath).start()
        ProcessHandle.current().destroy()
    }

    private fun shellQuote(value: String) = "'${value.replace("'", "'\\''")}'"
    private fun powershellQuote(value: String) = value.replace("'", "''")

    /** Returns null for non-numeric release tags, so malformed feeds cannot trigger false updates. */
    internal fun compareVersions(latest: String, installed: String): Int? {
        fun parts(value: String): List<Int>? {
            val match = Regex("^[vV]?(\\d+)\\.(\\d+)\\.(\\d+)(?:[-+].*)?$")
                .matchEntire(value) ?: return null
            return match.groupValues.drop(1).map { it.toIntOrNull() ?: return null }
        }
        val left = parts(latest) ?: return null
        val right = parts(installed) ?: return null
        for (index in 0..2) {
            val result = left[index].compareTo(right[index])
            if (result != 0) return result
        }
        return 0
    }
}
