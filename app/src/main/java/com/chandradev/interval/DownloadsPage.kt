package com.chandradev.interval

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil3.compose.AsyncImage
import kotlinx.coroutines.*

@Composable
internal fun DownloadPrompt(name: String, key: String, stream: StreamChoice, links: List<CaptionLink>,
    dismiss: () -> Unit, changed: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<CaptionLink?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    ActionSheet({ if (!busy) dismiss() }, { Text("Download") }, {
        Column {
            Text(name, fontWeight = FontWeight.SemiBold)
            Text(stream.name, color = muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text("Direct video files only. Embedded tracks stay with the video.", Modifier.padding(vertical = 10.dp), color = muted)
            if (links.isNotEmpty()) {
                Text("Extra subtitles · SRT or WebVTT", fontWeight = FontWeight.SemiBold)
                LazyColumn(Modifier.heightIn(max = 180.dp)) {
                    item { Option("None", selected == null) { selected = null } }
                    itemsIndexed(links) { i, link ->
                        Option(link.label + " · " + (i + 1), selected == link) { selected = link }
                    }
                }
            }
            if (error) Text("Couldn't start. Check storage and Android Download Manager.", color = showColor)
        }
    }, {
        TextButton(enabled = !busy, onClick = {
            busy = true
            val track = selected
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { OfflineMedia(context).start(key, name, stream, track) }
                    changed()
                    dismiss()
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { error = true; busy = false }
            }
        }) { Text("Download", color = sun) }
    }, { TextButton(dismiss, enabled = !busy) { Text("Cancel") } })
}

@Composable
internal fun SavedRow(row: SavedVideo, poster: String?, changed: () -> Unit, play: (() -> Unit)?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    val remove = if (row.busy && row.file == null) "Cancel download" else "Remove download"
    val entry = row.entry
    val size = android.text.format.Formatter.formatShortFileSize(context, row.bytes.coerceAtLeast(0))
    Row(Modifier.fillMaxWidth().actionSurface(RoundedCornerShape(18.dp), cardColor)
        .then(if (play != null) Modifier.clickable(onClickLabel = "Play offline", onClick = play) else Modifier)
        .padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (poster != null) AsyncImage(poster, null, Modifier.size(54.dp, 81.dp)
            .clip(RoundedCornerShape(8.dp)).background(ink).coverBorder(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(entry.name, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis, color = pageText)
            Text(row.status + " · " + size, fontSize = 13.sp, color = pageMuted)
            if (row.busy && row.file == null) {
                if (row.total > 0) LinearProgressIndicator(progress = { (row.bytes.toFloat() / row.total).coerceIn(0f,1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp), color = movieColor)
                else LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp), color = movieColor)
            }
            row.caption?.let { Text(it.label, fontSize = 12.sp, color = pageMuted) }
        }
        if (play != null) Icon(Icons.Rounded.PlayArrow, null, tint = accentText)
        IconButton({ confirm = true }) {
            Icon(if (row.busy) Icons.Rounded.Close else Icons.Rounded.DeleteOutline, remove, tint = pageMuted)
        }
    }
    if (confirm) ActionSheet({ confirm = false }, { Text(remove + "?") },
        { Text(entry.name + "\nWatch history and playback progress will be kept.") },
        { TextButton({
            confirm = false
            scope.launch {
                try { withContext(Dispatchers.IO) { OfflineMedia(context).remove(entry) } }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { android.widget.Toast.makeText(context, "Couldn't remove download", 0).show() }
                changed()
            }
        }) { Text(remove, color = showColor) } }, { TextButton({ confirm = false }) { Text("Keep") } })
}

@Composable
internal fun DownloadsPage(library: Library, open: OpenTitle) {
    var revision by remember { mutableIntStateOf(0) }
    val rows = savedVideos(revision = revision) ?: return
    val visible = rows.filter { library.find(it.entry.titleId)?.series?.let { series -> series in library.content.kinds } != false }
    val size = android.text.format.Formatter.formatShortFileSize(LocalContext.current, visible.sumOf { it.bytes.coerceAtLeast(0) })
    LazyColumn(contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 180.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(if (visible.isEmpty()) "Use the download icon on a stream to watch it offline." else "$size on this device",
            Modifier.padding(6.dp), color = pageMuted) }
        items(visible, key = { it.entry.token }) { row ->
            val title = library.find(row.entry.titleId)
            SavedRow(row, title?.posterUrl, { revision++ }, if (row.file == null || title == null) null else ({
                library.continuing.offline(title.id, row.entry.key.substringAfterLast(':'))
                open(title, Rect.Zero)
            }))
        }
    }
}
