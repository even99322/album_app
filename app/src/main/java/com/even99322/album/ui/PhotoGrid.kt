package com.even99322.album.ui

import android.content.Context
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.even99322.album.R
import com.even99322.album.data.Photo
import com.even99322.album.data.PhotoStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** 直向時每列幾張；所有網格共用，下次打開也記得。 */
class GridColumns(context: Context) {
    private val prefs = context.getSharedPreferences("grid", Context.MODE_PRIVATE)
    private val _count = MutableStateFlow(prefs.getInt("columns", 3).takeIf { it in STEPS } ?: 3)
    val count = _count.asStateFlow()

    /** 正數變多張、負數變少張；到頭就停住。 */
    fun step(by: Int) = set((STEPS.indexOf(_count.value) + by).coerceIn(STEPS.indices))

    /** 給按鈕用，輪流切換。 */
    fun next() = set((STEPS.indexOf(_count.value) + 1) % STEPS.size)

    private fun set(index: Int) {
        _count.value = STEPS[index]
        prefs.edit().putInt("columns", STEPS[index]).apply()
    }

    private companion object {
        val STEPS = listOf(2, 3, 4, 6)
    }
}

private val GAP = 2.dp

/** 以螢幕短邊換算格子大小，橫向時同樣大小的格子會自動排進更多張。 */
@Composable
fun photoCells(columns: Int): GridCells {
    val shortSide = LocalConfiguration.current.smallestScreenWidthDp.dp
    // 少算 1dp，避免像素捨入後少掉一欄
    return GridCells.Adaptive((shortSide - GAP * (columns - 1)) / columns - 1.dp)
}

/** 兩指撐開或捏合時切換每列張數；單指捲動不受影響。 */
fun Modifier.pinchColumns(columns: GridColumns) = pointerInput(columns) {
    awaitEachGesture {
        var zoom = 1f
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) {
                zoom *= event.calculateZoom()
                event.changes.forEach { it.consume() }
                if (zoom > 1.3f) {
                    columns.step(-1)
                    zoom = 1f
                } else if (zoom < 0.77f) {
                    columns.step(1)
                    zoom = 1f
                }
            }
        } while (event.changes.any { it.pressed })
    }
}

@Composable
fun ColumnsButton(columns: GridColumns) {
    val count by columns.count.collectAsStateWithLifecycle()
    IconButton(onClick = columns::next) { Icon(painterResource(R.drawable.ic_grid), "目前每列 $count 張，切換") }
}

/** 依月份分段的相片網格。[selectedIds] 為 null 代表不是選取模式。 */
@Composable
fun PhotoGrid(
    store: PhotoStore,
    photos: List<Photo>,
    columns: GridColumns,
    selectedIds: Set<String>?,
    bottomPadding: Dp,
    onClick: (Photo) -> Unit,
    onLongClick: ((Photo) -> Unit)? = null,
    header: LazyGridScope.() -> Unit = {},
) {
    val count by columns.count.collectAsStateWithLifecycle()
    val months = remember(photos) {
        val zone = ZoneId.systemDefault()
        photos.groupBy { YearMonth.from(Instant.ofEpochMilli(it.takenAt).atZone(zone)) }
    }
    LazyVerticalGrid(
        columns = photoCells(count),
        contentPadding = PaddingValues(bottom = bottomPadding),
        horizontalArrangement = Arrangement.spacedBy(GAP),
        verticalArrangement = Arrangement.spacedBy(GAP),
        modifier = Modifier.fillMaxSize().pinchColumns(columns),
    ) {
        header()
        months.forEach { (month, group) ->
            item(key = month.toString(), span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "${month.year} 年 ${month.monthValue} 月",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
                )
            }
            items(group, key = { it.id }) { photo ->
                PhotoCell(
                    model = store.thumb(photo),
                    description = photo.name,
                    durationMs = photo.durationMs,
                    // 縮圖短邊 480px，每列兩張時會糊
                    sharp = if (count == 2 && !photo.isVideo) store.file(photo) else null,
                    selected = selectedIds?.contains(photo.id),
                    onClick = { onClick(photo) },
                    onLongClick = onLongClick?.let { { it(photo) } },
                )
            }
        }
    }
}
