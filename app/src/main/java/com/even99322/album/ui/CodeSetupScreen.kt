package com.even99322.album.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.even99322.album.AppLock
import com.even99322.album.data.Space
import com.even99322.album.stock.ALL_STOCKS
import com.even99322.album.stock.StockFeed
import com.even99322.album.stock.WATCHLIST

/** 還沒有開啟順序時（剛安裝，或從 1.1.1 以前升級）顯示一次。 */
@Composable
fun WelcomeScreen(lock: AppLock) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text("相簿藏在股市畫面後面", style = MaterialTheme.typography.headlineSmall)
        Text("之後打開 App 只會看到股市。依序點你指定的 ${AppLock.CODE_LENGTH} 檔股票，才會打開相簿。")
        Text("已經存在 App 裡的相片和影片不受影響。", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = { lock.requestSetup(context) }, modifier = Modifier.fillMaxWidth()) { Text("設定開啟順序") }
    }
}

/** 點兩次相同的順序才算設定完成。 */
@Composable
fun CodeSetupScreen(feed: StockFeed, lock: AppLock, space: Space, onDone: () -> Unit, onCancel: (() -> Unit)?) {
    val redUp by feed.redUp.collectAsStateWithLifecycle()
    val colors = StockColors(redUp)
    DarkSystemBars()
    val quotes by feed.quotes.collectAsStateWithLifecycle()
    val history by feed.history.collectAsStateWithLifecycle()
    KeepUpdated(feed) { WATCHLIST.first() }

    var first by remember { mutableStateOf<List<String>?>(null) }
    var entered by remember { mutableStateOf(emptyList<String>()) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun restart(reason: String?) {
        first = null
        entered = emptyList()
        problem = reason
    }

    fun tap(symbol: String) {
        problem = null
        entered = entered + symbol
        if (entered.size < AppLock.CODE_LENGTH) return
        when {
            first == null && !lock.accepts(space, entered) -> restart("這組順序不能用，請換一組")
            first == null -> {
                first = entered
                entered = emptyList()
            }
            first == entered -> {
                lock.setCode(space, entered)
                onDone()
            }
            else -> restart("兩次點的不一樣，請重新設定")
        }
    }

    BackHandler(enabled = onCancel != null) { onCancel?.invoke() }

    Column(
        Modifier.fillMaxSize().background(colors.background).safeDrawingPadding(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                if (space == Space.MAIN) "設定開啟順序" else "設定隱藏相簿的順序",
                color = colors.ink,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            )
            // 錯誤訊息和說明共用同一行，清單才不會上下跳動害人點錯
            Text(
                problem ?: if (first == null) "依序點 ${AppLock.CODE_LENGTH} 檔股票，可以重複。" else "再依同樣順序點一次確認。",
                color = if (problem != null) MaterialTheme.colorScheme.error else colors.ink,
                maxLines = 1,
            )
            Text(
                if (space == Space.MAIN) {
                    "忘記時，長按股市畫面左上角的「市場」，驗證指紋或螢幕鎖後就能重設。"
                } else {
                    "請務必記住。忘記這組順序就打不開隱藏相簿，App 裡沒有重設的方法。"
                },
                color = colors.muted,
                fontSize = 13.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(AppLock.CODE_LENGTH) { i ->
                    val name = entered.getOrNull(i)?.let { symbol -> ALL_STOCKS.first { it.symbol == symbol }.name }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(40.dp)
                            .border(1.dp, if (name == null) colors.line else colors.ink, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(name ?: "${i + 1}", color = if (name == null) colors.muted else colors.ink, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }
        // 和股市畫面的「自選股」是同一份清單，設定時看到的和之後要點的才會一致
        // 只捲動清單，點到哪一格一直看得到
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            StockList(ALL_STOCKS, quotes, history, colors, selected = null) { tap(it.symbol) }
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            if (onCancel != null) TextButton(onClick = onCancel) { Text("取消", color = colors.accent) }
            if (first != null || entered.isNotEmpty()) TextButton(onClick = { restart(null) }) { Text("重來", color = colors.accent) }
        }
    }
}
