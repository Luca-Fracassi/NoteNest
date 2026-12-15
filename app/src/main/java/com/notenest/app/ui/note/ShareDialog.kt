package com.notenest.app.ui.note

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.notenest.app.R
import com.notenest.app.model.Block
import com.notenest.app.model.ImageBlock
import com.notenest.app.share.NoteSharer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File

private enum class ShareMode { TEXT, TEXT_ONLY, PDF }

/** "Share as": text and images (first, the usual choice) or PDF; then the system chooser opens. */
@Composable
fun ShareNoteDialog(title: String, blocks: List<Block>, fileFor: (String) -> File, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<ShareMode?>(null) }
    val sharer = remember(context) { NoteSharer(context, fileFor) }
    val hasImages = remember(blocks) { blocks.any { it is ImageBlock } }

    fun share(mode: ShareMode) {
        if (busy != null) return
        busy = mode
        scope.launch {
            try {
                when (mode) {
                    ShareMode.TEXT -> if (sharer.shareText(title, blocks)) {
                        Toast.makeText(context, R.string.share_text_copied, Toast.LENGTH_LONG).show()
                    }
                    ShareMode.TEXT_ONLY -> sharer.shareText(title, blocks, withImages = false)
                    ShareMode.PDF -> sharer.sharePdf(title, blocks)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, R.string.share_error, Toast.LENGTH_SHORT).show()
            }
            busy = null
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = { if (busy == null) onDismiss() },
        title = { Text(stringResource(R.string.share_as)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ShareOption(Icons.AutoMirrored.Outlined.Notes, R.string.share_text_images, R.string.share_text_images_desc, busy == ShareMode.TEXT, busy == null) { share(ShareMode.TEXT) }
                if (hasImages) {
                    ShareOption(Icons.Outlined.TextFields, R.string.share_text_only, R.string.share_text_only_desc, busy == ShareMode.TEXT_ONLY, busy == null) { share(ShareMode.TEXT_ONLY) }
                }
                ShareOption(Icons.Outlined.PictureAsPdf, R.string.share_pdf, R.string.share_pdf_desc, busy == ShareMode.PDF, busy == null) { share(ShareMode.PDF) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss, enabled = busy == null) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ShareOption(icon: ImageVector, label: Int, description: Int, working: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (working) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
            else Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(stringResource(if (working) R.string.share_preparing else label), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(description), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
