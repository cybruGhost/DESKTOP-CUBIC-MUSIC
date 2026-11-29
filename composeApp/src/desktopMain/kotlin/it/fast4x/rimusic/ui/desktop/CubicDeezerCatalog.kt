package app.it.fast4x.rimusic.ui.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.util.concurrent.TimeUnit

internal data class CubicDeezerTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val coverUrl: String?,
    val durationSeconds: Int?
) {
    val searchQuery: String get() = listOf(title, artist).filter(String::isNotBlank).joinToString(" ")
}

/** Deezer supplies extra catalog results; playback is matched to a YouTube Music ID. */
internal object CubicDeezerCatalog {
    private const val BASE_URL = "https://api.deezer.com"
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun chartTracks(limit: Int = 20): List<CubicDeezerTrack> = getTracks("/chart/0/tracks", limit)

    suspend fun searchTracks(query: String, limit: Int = 20): List<CubicDeezerTrack> {
        val cleaned = query.trim()
        if (cleaned.length < 2) return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching {
                val url = BASE_URL.toHttpUrl().newBuilder()
                    .addPathSegments("search")
                    .addQueryParameter("q", cleaned)
                    .addQueryParameter("limit", limit.coerceIn(1, 50).toString())
                    .build()
                fetchTracks(url.toString())
            }.getOrDefault(emptyList())
        }
    }

    private suspend fun getTracks(path: String, limit: Int): List<CubicDeezerTrack> = withContext(Dispatchers.IO) {
        runCatching { fetchTracks("$BASE_URL$path?limit=${limit.coerceIn(1, 50)}") }.getOrDefault(emptyList())
    }

    private fun fetchTracks(url: String): List<CubicDeezerTrack> {
        val request = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "CubicMusic/1.0")
            .get().build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use emptyList()
            val payload = response.body.string().takeIf(String::isNotBlank) ?: return@use emptyList()
            val tracks = json.parseToJsonElement(payload).jsonObject["data"]?.jsonArray.orEmpty()
            tracks.mapNotNull { value ->
                runCatching {
                    val item = value.jsonObject
                    val artist = item["artist"]?.jsonObject
                    val album = item["album"]?.jsonObject
                    val id = item["id"]?.jsonPrimitive?.contentOrNull ?: return@runCatching null
                    val title = item["title"]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank) ?: return@runCatching null
                    CubicDeezerTrack(
                        id = id,
                        title = title,
                        artist = artist?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty(),
                        album = album?.get("title")?.jsonPrimitive?.contentOrNull.orEmpty(),
                        coverUrl = listOf("cover_xl", "cover_big", "cover_medium")
                            .firstNotNullOfOrNull { album?.get(it)?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank) },
                        durationSeconds = item["duration"]?.jsonPrimitive?.intOrNull
                    )
                }.getOrNull()
            }.distinctBy(CubicDeezerTrack::id)
        }
    }
}
