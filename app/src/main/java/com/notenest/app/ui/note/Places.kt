package com.notenest.app.ui.note

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notenest.app.R
import com.notenest.app.model.LocationBlock
import com.notenest.app.model.PlaceParser
import com.notenest.app.model.SharedPlace
import com.notenest.app.ui.components.PlainTextField

/**
 * "Add a place": search it in the maps app (then Share › NoteNest brings it back here), or paste the
 * link of a place.
 */
@Composable
fun AddPlaceDialog(onSearchInMaps: (query: String) -> Unit, onAdd: (SharedPlace) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val pasted = remember(text) { PlaceParser.parse(text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Place, null) },
        title = { Text(stringResource(R.string.place_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.place_add_hint), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.place_query)) },
                    trailingIcon = {
                        IconButton(onClick = { clipboard.getText()?.text?.let { text = it } }) {
                            Icon(Icons.Outlined.ContentPaste, stringResource(R.string.place_paste))
                        }
                    },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (pasted != null) {
                    Text(
                        stringResource(R.string.place_link_found, pasted.name.ifBlank { stringResource(R.string.place_default_name) }),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        confirmButton = {
            if (pasted != null) TextButton(onClick = { onAdd(pasted) }) { Text(stringResource(R.string.place_add_confirm)) }
            else TextButton(onClick = { onSearchInMaps(text) }) { Text(stringResource(R.string.place_search_in_maps)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Opens the maps app on a search for [query], or just opens it when [query] is blank. Returns false if there is none. */
fun openMapsApp(context: Context, query: String): Boolean {
    val search = Intent(Intent.ACTION_VIEW, Uri.parse(PlaceParser.searchUri(query.ifBlank { " " })))
    return try {
        if (query.isNotBlank()) {
            context.startActivity(search)
        } else {
            // Nothing to search: open the default maps app on its own screen, if there is a default one.
            val resolved = context.packageManager.resolveActivity(search, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
            val launch = resolved?.takeUnless { it.packageName == "android" || it.name.contains("Resolver") }
                ?.let { context.packageManager.getLaunchIntentForPackage(it.packageName) }
            context.startActivity(launch ?: Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")))
        }
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}

/** Opens a place's link (in the maps app that handles it, else the browser). */
fun openPlace(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.place_cannot_open, Toast.LENGTH_SHORT).show()
    }
}

/** Read-only place: the name as a link to the maps app, with the address under it. */
@Composable
fun PlaceView(block: LocationBlock) {
    val context = LocalContext.current
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).clickable { openPlace(context, block.url) }.padding(vertical = 4.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Place, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 10.dp))
        Column {
            Text(
                block.name.ifBlank { stringResource(R.string.place_default_name) },
                style = MaterialTheme.typography.bodyLarge.copy(textDecoration = TextDecoration.Underline),
                color = MaterialTheme.colorScheme.primary,
            )
            if (block.address.isNotBlank()) {
                Text(
                    block.address,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Place while editing: the shown name can be changed (e.g. "Marco's dinner"); the link stays. */
@Composable
fun PlaceEditor(block: LocationBlock, onChange: (LocationBlock) -> Unit) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Place, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 10.dp))
        Column(Modifier.weight(1f)) {
            PlainTextField(
                value = block.name,
                onValueChange = { onChange(block.copy(name = it.replace("\n", " "))) },
                placeholder = stringResource(R.string.place_name),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                block.address.ifBlank { block.url },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = { openPlace(context, block.url) }) {
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.place_open), modifier = Modifier.size(20.dp))
        }
    }
}
