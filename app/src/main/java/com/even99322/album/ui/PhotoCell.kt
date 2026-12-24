package com.even99322.album.ui

import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

/**
 * @param durationMs 影片長度，相片為 0。
 * @param sharp 格子很大時改用的原檔，載入前先顯示 [model]。
 * @param selected null 代表目前不是選取模式。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotoCell(
    model: Any,
    description: String,
    durationMs: Long,
    sharp: Any? = null,
    selected: Boolean?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Box(
        Modifier
            .aspectRatio(1f)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .semantics { if (selected != null) this.selected = selected }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        val image = Modifier.fillMaxSize().padding(if (selected == true) 10.dp else 0.dp)
        AsyncImage(model, description, image, contentScale = ContentScale.Crop)
        if (sharp != null) AsyncImage(sharp, null, image, contentScale = ContentScale.Crop)
        if (durationMs > 0) {
            Text(
                "▶ ${DateUtils.formatElapsedTime(durationMs / 1000)}",
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            )
        }
        if (selected != null) {
            val primary = MaterialTheme.colorScheme.primary
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
                    .background(if (selected) primary else Color.Black.copy(alpha = 0.3f), CircleShape)
                    .border(1.5.dp, if (selected) primary else Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(Icons.Default.Check, null, Modifier.size(16.dp), MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
    }
}
