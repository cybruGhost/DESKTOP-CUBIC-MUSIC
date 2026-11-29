package app.it.fast4x.rimusic

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.annotation.ExperimentalCoilApi
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import okio.FileSystem
import org.jetbrains.compose.resources.painterResource
import rimusic.composeapp.generated.resources.Res
import rimusic.composeapp.generated.resources.app_icon
import rimusic.composeapp.generated.resources.loader

@OptIn(ExperimentalCoilApi::class)
fun getAsyncImageLoader(context: PlatformContext) =
    ImageLoader.Builder(context)
        //.placeholder(Res.drawable.loader)
        //.error(Res.drawable.app_icon)
        //.fallback(Res.drawable.app_icon)
        .memoryCachePolicy(CachePolicy.ENABLED)
        .memoryCache {
            MemoryCache.Builder().maxSizePercent(context, 0.12).strongReferencesEnabled(false).build()
        }
        .diskCachePolicy(CachePolicy.ENABLED)
        .networkCachePolicy(CachePolicy.ENABLED).diskCache {
            newDiskCache()
        }
        .build()

fun newDiskCache(): DiskCache {
    return DiskCache.Builder().directory(FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "image_cache")
        .maxSizeBytes(384L * 1024 * 1024)
        .build()
}
