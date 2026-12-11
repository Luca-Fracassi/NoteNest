package com.notenest.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notenest.app.data.TagEntity

/** Palette offered when choosing a tag color. */
val TagPalette: List<Int> = listOf(
    0xFFE53935, 0xFFD81B60, 0xFF8E24AA, 0xFF5E35B1, 0xFF3949AB, 0xFF1E88E5,
    0xFF039BE5, 0xFF00ACC1, 0xFF00897B, 0xFF43A047, 0xFF7CB342, 0xFFC0CA33,
    0xFFFDD835, 0xFFFFB300, 0xFFFB8C00, 0xFFF4511E, 0xFF6D4C41, 0xFF757575,
    0xFF546E7A, 0xFF212121,
).map { it.toInt() }

// Black or white, whichever contrasts more with the tag color (WCAG threshold).
fun contentColorFor(background: Color): Color = if (background.luminance() > 0.179f) Color.Black else Color.White

@Composable
fun TagChip(tag: TagEntity, small: Boolean = false) {
    val bg = Color(tag.color)
    Surface(color = bg, shape = RoundedCornerShape(50)) {
        Text(
            text = tag.name,
            color = contentColorFor(bg),
            style = if (small) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(
                horizontal = if (small) 7.dp else 10.dp,
                vertical = if (small) 1.dp else 4.dp,
            ),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagRow(
    tags: List<TagEntity>,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    maxTags: Int = Int.MAX_VALUE,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(4.dp),
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = horizontalArrangement,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tags.take(maxTags).forEach { TagChip(it, small) }
        if (tags.size > maxTags) {
            Text(
                "+${tags.size - maxTags}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
fun ColorDot(color: Int, modifier: Modifier = Modifier, size: Int = 20) {
    Box(modifier.size(size.dp).clip(CircleShape).background(Color(color)))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPalette(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TagPalette.forEach { c ->
            val color = Color(c)
            val isSelected = c == selected
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(color)
                    .then(
                        if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                        else Modifier
                    )
                    .clickable { onSelect(c) },
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) Icon(Icons.Filled.Check, null, tint = contentColorFor(color), modifier = Modifier.size(20.dp))
            }
        }
    }
}
