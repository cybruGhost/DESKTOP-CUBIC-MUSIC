package app.it.fast4x.rimusic.ui.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import database.entities.Album
import database.entities.Song
import database.entities.SongEntity
import java.io.File

internal enum class CubicSongCollection {
    All,
    Recent,
    Favorites,
    Cached
}

@Composable
internal fun CubicSongsPage(
    songs: List<SongEntity>,
    collection: CubicSongCollection,
    currentSongId: String?,
    onSongClick: (Song) -> Unit,
    downloadedIds: Set<String> = emptySet(),
    downloadProgress: Map<String, Float> = emptyMap(),
    onDownload: (Song) -> Unit = {},
    onRemoveFromLibrary: ((Song) -> Unit)? = null
) {
    val visibleSongs = when (collection) {
        CubicSongCollection.All -> songs.sortedBy { it.song.title.lowercase() }
        CubicSongCollection.Recent -> songs
        CubicSongCollection.Favorites -> songs.filter { it.song.isLiked }.sortedByDescending { it.song.likedAt }
        CubicSongCollection.Cached -> songs.sortedBy { it.song.title.lowercase() }
    }
    val (title, subtitle, emptyTitle, emptyMessage) = when (collection) {
        CubicSongCollection.All -> listOf("Songs", "Your desktop library", "Your library is empty", "Songs you play or save will appear here.")
        CubicSongCollection.Recent -> listOf("Recently played", "Your listening history", "No recent plays yet", "Play something from Browse to start your history.")
        CubicSongCollection.Favorites -> listOf("Favorite songs", "Tracks you marked with a heart", "No favorites yet", "Use the heart in Now Playing to save a track.")
        CubicSongCollection.Cached -> listOf("Cached songs", "Available without a connection", "No downloads yet", "Use the download button in Now Playing or Up next.")
    }

    if (visibleSongs.isEmpty()) {
        Column(Modifier.fillMaxSize()) {
            CubicPageHeader(title, subtitle, 0)
            Box(Modifier.weight(1f).fillMaxWidth()) { CubicEmptyState(emptyTitle, emptyMessage) }
        }
        return
    }

    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LazyColumn(state = state, modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp).cubicKeyboardScroll(state, scope)) {
        item { CubicPageHeader(title, subtitle, visibleSongs.size) }
        itemsIndexed(visibleSongs, key = { _, entity -> entity.song.id }) { index, entity ->
            CubicLibrarySongRow(
                index = index + 1,
                entity = entity,
                isPlaying = entity.song.id == currentSongId,
                downloadedIds = downloadedIds,
                downloadProgress = downloadProgress,
                showRemoveFromLibrary = collection == CubicSongCollection.All && onRemoveFromLibrary != null,
                onClick = { onSongClick(entity.song) },
                onDownload = onDownload,
                onRemoveFromLibrary = { onRemoveFromLibrary?.invoke(entity.song) }
            )
        }
        item { Spacer(Modifier.height(28.dp)) }
    }
}

/** A real file-backed view of Downloads. Orphaned files remain visible and can be opened or removed. */
@Composable
internal fun CubicDownloadsPage(
    files: List<File>,
    librarySongs: List<SongEntity>,
    currentSongId: String?,
    onSongClick: (Song) -> Unit,
    onReveal: (File) -> Unit,
    onDelete: (File) -> Unit
) {
    val songsByFile = remember(files, librarySongs) {
        librarySongs.associateBy { CubicDownloadStore.safeId(it.song.id) }
    }
    if (files.isEmpty()) {
        Column(Modifier.fillMaxSize()) {
            CubicPageHeader("Downloads", "Files saved on this computer", 0)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                CubicEmptyState("No downloads yet", "Use the download button on any track to keep it offline.")
            }
        }
        return
    }

    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LazyColumn(state = state, modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp).cubicKeyboardScroll(state, scope)) {
        item { CubicPageHeader("Downloads", "Files saved on this computer", files.size) }
        itemsIndexed(files, key = { _, file -> file.absolutePath }) { index, file ->
            val song = songsByFile[file.nameWithoutExtension]?.song
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (song?.id == currentSongId) CubicColors.AccentSoft else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable(enabled = song != null) { song?.let(onSongClick) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                    if (song?.id == currentSongId) Icon(Icons.Rounded.PlayArrow, null, tint = CubicColors.Accent, modifier = Modifier.size(19.dp))
                    else Text((index + 1).toString().padStart(2, '0'), color = CubicColors.TextMuted, fontSize = 10.sp)
                }
                if (song != null) CubicArtwork(song.thumbnailUrl, Modifier.size(48.dp), 11.dp)
                else Box(Modifier.size(48.dp).clip(RoundedCornerShape(11.dp)).background(CubicColors.PanelRaised), contentAlignment = Alignment.Center) {
                    Text(file.extension.uppercase().take(4), color = CubicColors.TextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(song?.title ?: file.nameWithoutExtension, color = if (song?.id == currentSongId) CubicColors.Accent else CubicColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song?.artistsText.orEmpty().ifBlank { "${file.extension.uppercase()} • ${file.length() / (1024 * 1024)} MB" }, color = CubicColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { onReveal(file) }) {
                    Icon(Icons.Rounded.FolderOpen, "Show file", tint = CubicColors.TextSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onDelete(file) }) {
                    Icon(Icons.Rounded.Delete, "Remove download", tint = CubicColors.TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(3.dp))
        }
        item { Spacer(Modifier.height(28.dp)) }
    }
}

@Composable
private fun CubicLibrarySongRow(
    index: Int,
    entity: SongEntity,
    isPlaying: Boolean,
    downloadedIds: Set<String>,
    downloadProgress: Map<String, Float>,
    showRemoveFromLibrary: Boolean,
    onClick: () -> Unit,
    onDownload: (Song) -> Unit,
    onRemoveFromLibrary: () -> Unit
) {
    var confirmRemove by remember(entity.song.id) { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isPlaying) CubicColors.AccentSoft else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (isPlaying) Icon(Icons.Rounded.PlayArrow, null, tint = CubicColors.Accent, modifier = Modifier.size(19.dp))
            else Text(index.toString().padStart(2, '0'), color = CubicColors.TextMuted, fontSize = 10.sp)
        }
        CubicArtwork(entity.song.thumbnailUrl, Modifier.size(48.dp), 11.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(entity.song.title, color = if (isPlaying) CubicColors.Accent else CubicColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(entity.song.artistsText.orEmpty(), color = CubicColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        entity.albumTitle?.let {
            Text(it, color = CubicColors.TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(0.5f))
        }
        if (entity.song.isLiked) Icon(Icons.Rounded.Favorite, null, tint = CubicColors.Accent, modifier = Modifier.size(17.dp))
        Text(entity.song.durationText.orEmpty(), color = CubicColors.TextMuted, fontSize = 11.sp)
        DownloadButton(entity.song, downloadedIds, downloadProgress, onDownload)
        if (showRemoveFromLibrary) {
            IconButton(onClick = { confirmRemove = true }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Delete, "Remove from library", tint = CubicColors.TextSecondary, modifier = Modifier.size(18.dp))
            }
        }
    }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove from library?") },
            text = {
                Text(
                    if (entity.song.id in downloadedIds) "This also removes the offline download."
                    else "This track will be removed from your desktop library."
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmRemove = false; onRemoveFromLibrary() }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } }
        )
    }
}

@Composable
internal fun CubicAlbumsPage(albums: List<Album>, onAlbumClick: (String) -> Unit) {
    if (albums.isEmpty()) {
        Column(Modifier.fillMaxSize()) {
            CubicPageHeader("Albums", "Saved in your desktop library", 0)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                CubicEmptyState("No saved albums", "Albums added to the desktop library will appear here.")
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        CubicPageHeader("Albums", "Saved in your desktop library", albums.size)
        val gridState = rememberLazyGridState()
        LazyVerticalGrid(
            columns = GridCells.Adaptive(158.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
            state = gridState,
            modifier = Modifier.fillMaxSize().cubicGridSwipe(gridState)
        ) {
            items(albums.sortedBy { it.title.orEmpty().lowercase() }, key = { it.id }) { album ->
                CubicMediaCard(
                    title = album.title.orEmpty(),
                    subtitle = listOfNotNull(album.authorsText, album.year).joinToString(" • "),
                    thumbnailUrl = album.thumbnailUrl,
                    onClick = { onAlbumClick(album.id) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
internal fun CubicArtistsPage(
    data: CubicDiscoveryData?,
    isLoading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onArtistClick: (String) -> Unit
) {
    val artists = data?.related?.artists.orEmpty().distinctBy { it.key }
    when {
        data == null && isLoading -> CubicLoadingState("Loading artists")
        artists.isEmpty() && error != null -> CubicErrorState(error, onRetry)
        artists.isEmpty() -> CubicEmptyState("No artists returned", "Refresh the live catalog to try again.")
        else -> Column(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
            CubicPageHeader("Artists", "Voices to put in rotation", artists.size)
            val gridState = rememberLazyGridState()
            LazyVerticalGrid(
                columns = GridCells.Adaptive(132.dp),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                state = gridState,
                modifier = Modifier.fillMaxSize().cubicGridSwipe(gridState)
            ) {
                items(artists, key = { it.key }) { artist ->
                    CubicArtistCard(artist) { onArtistClick(artist.key) }
                }
            }
        }
    }
}

@Composable
internal fun CubicPlaylistsPage(
    data: CubicDiscoveryData?,
    isLoading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onPlaylistClick: (String) -> Unit
) {
    val playlists = data?.related?.playlists.orEmpty().distinctBy { it.key }
    when {
        data == null && isLoading -> CubicLoadingState("Loading playlists")
        playlists.isEmpty() && error != null -> CubicErrorState(error, onRetry)
        playlists.isEmpty() -> CubicEmptyState("No playlists returned", "Refresh the live catalog to try again.")
        else -> Column(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
            CubicPageHeader("Playlists", "Collections from the live catalog", playlists.size)
            val gridState = rememberLazyGridState()
            LazyVerticalGrid(
                columns = GridCells.Adaptive(158.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                state = gridState,
                modifier = Modifier.fillMaxSize().cubicGridSwipe(gridState)
            ) {
                items(playlists, key = { it.key }) { playlist ->
                    CubicMediaCard(
                        title = playlist.title.orEmpty(),
                        subtitle = playlist.channel?.name ?: playlist.songCount?.let { "$it songs" }.orEmpty(),
                        thumbnailUrl = playlist.thumbnail?.url,
                        onClick = { onPlaylistClick(playlist.key) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun CubicPageHeader(title: String, subtitle: String, count: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 20.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, color = CubicColors.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = CubicColors.TextSecondary, fontSize = 12.sp)
        }
        Text("$count ${if (count == 1) "item" else "items"}", color = CubicColors.TextMuted, fontSize = 11.sp)
    }
}
