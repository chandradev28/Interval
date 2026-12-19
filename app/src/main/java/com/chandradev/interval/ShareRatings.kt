package com.chandradev.interval

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import java.io.File

@Composable
internal fun ShareRatings(layer: GraphicsLayer, name: String, credit: GraphCredit?, enabled: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }
    IconButton(enabled = enabled && !sharing, modifier = Modifier.size(36.dp).glass(CircleShape),
        onClick = {
            sharing = true
            scope.launch {
                try {
                    val bitmap = layer.toImageBitmap().asAndroidBitmap()
                    val link = credit?.url ?: "https://www.themoviedb.org/"
                    val uri = withContext(Dispatchers.IO) {
                        val dir = File(context.cacheDir, "episode-shares").apply { mkdirs() }
                        dir.listFiles()?.filter { it.name.startsWith("ratings-") &&
                            System.currentTimeMillis() - it.lastModified() > 86400000L }?.forEach { it.delete() }
                        val file = File.createTempFile("ratings-", ".png", dir)
                        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                        FileProvider.getUriForFile(context, "${context.packageName}.episodeart", file)
                    }
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_TEXT, "$name · Episode ratings\n$link")
                        clipData = ClipData.newUri(context.contentResolver, "Episode ratings", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(send, "Share episode ratings"))
                } catch (e: CancellationException) { throw e } catch (_: Exception) {
                    Toast.makeText(context, "Couldn’t share this chart.", Toast.LENGTH_SHORT).show()
                } finally { sharing = false }
            }
        }) { Icon(Icons.Rounded.Share, "Share visible ratings chart", Modifier.size(18.dp)) }
}
