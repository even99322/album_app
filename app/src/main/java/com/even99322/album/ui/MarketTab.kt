package com.even99322.album.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.even99322.album.AppLock
import com.even99322.album.stock.ALL_STOCKS
import com.even99322.album.stock.Close
import com.even99322.album.stock.GLOBAL
import com.even99322.album.stock.INDICES
import com.even99322.album.stock.Quote
import com.even99322.album.stock.Stock
import com.even99322.album.stock.StockFeed
import com.even99322.album.stock.TAIEX
import com.even99322.album.stock.WATCHLIST
import com.even99322.album.stock.monthPercent
import com.even99322.album.stock.searchStocks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.abs

private val CARD = RoundedCornerShape(12.dp)
private val INNER = RoundedCornerShape(10.dp)

/** 沒按「查看全部」時顯示幾張。 */
private const val PREVIEW = 8

@Composable
fun MarketTab(feed: StockFeed, lock: AppLock, colors: StockColors, symbol: String, onSelect: (String) -> Unit) {
    val context = LocalContext.current
    val quotes by feed.quotes.collectAsStateWithLifecycle()
    val history by feed.history.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var showAll by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = query.isNotEmpty()) { query = "" }

    // 卡片和清單都能用來點開啟順序
    val tap = { stock: Stock ->
        onSelect(stock.symbol)
        lock.tap(stock.symbol)?.let { lock.requestOpen(context, it) }
        Unit
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Header(feed, lock, colors)
        SearchBox(query, colors) { query = it }
        if (query.isNotBlank()) {
            SearchResults(feed, query, quotes, history, colors, symbol, onSelect, tap)
            return@Column
        }
        Row(
            Modifier.padding(horizontal = 10.dp).height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            INDICES.forEach { stock ->
                IndexCard(stock, quotes[stock.symbol], colors, stock.symbol == symbol, Modifier.weight(1f)) { tap(stock) }
            }
        }
        GlobalMarkets(quotes, history, colors, symbol, showAll, { showAll = !showAll }, tap)
        val selected = ALL_STOCKS.find { it.symbol == symbol } ?: TAIEX
        StockPanel(selected, quotes[selected.symbol], history[selected.symbol].orEmpty(), colors)
        SectionTitle("自選股", "今日漲跌", colors)
        StockList(WATCHLIST, quotes, history, colors, symbol, tap)
        Text(
            "資料來源：臺灣證券交易所、臺灣期貨交易所、Yahoo Finance",
            color = colors.muted,
            fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

@Composable
private fun Header(feed: StockFeed, lock: AppLock, colors: StockColors) {
    val context = LocalContext.current
    val refreshing by feed.refreshing.collectAsStateWithLifecycle()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.weight(1f)) {
            Text(
                "市場",
                color = colors.ink,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                // 忘記順序時的後路：長按標題，驗證指紋後重新設定
                modifier = Modifier.pointerInput(Unit) {
                    detectTapGestures(
                        onLongPress = {
                            if (lock.canVerify) {
                                lock.requestSetup(context)
                            } else {
                                Toast.makeText(context, "請先設定手機螢幕鎖", Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                },
            )
        }
        Text(
            "延遲報價",
            color = colors.muted,
            fontSize = 12.sp,
            modifier = Modifier
                .background(colors.inner, CircleEnds)
                .border(1.dp, colors.line, CircleEnds)
                .padding(horizontal = 9.dp, vertical = 3.dp),
        )
        Text(
            "重新整理",
            color = Color.White,
            fontSize = 14.sp,
            modifier = Modifier
                .alpha(if (refreshing) 0.5f else 1f)
                .clip(INNER)
                .background(colors.accent)
                .clickable(enabled = !refreshing, onClick = feed::refresh)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

private val CircleEnds = RoundedCornerShape(50)

@Composable
private fun SearchBox(query: String, colors: StockColors, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    val text = TextStyle(color = colors.ink, fontSize = 16.sp)
    BasicTextField(
        query,
        onChange,
        singleLine = true,
        textStyle = text,
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions { focus.clearFocus() },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .background(colors.card, CARD)
            .border(1.dp, colors.line, CARD)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        decorationBox = { field ->
            if (query.isEmpty()) {
                Text("搜尋：2330、台積電、AAPL、豐田、7203.T", style = text.copy(color = Color(0xFF757575)), maxLines = 1)
            }
            field()
        },
    )
}

private sealed interface Lookup {
    data object Idle : Lookup
    data object Running : Lookup
    data class Found(val stock: Stock) : Lookup
    data class Failed(val reason: String) : Lookup
}

@Composable
private fun SearchResults(
    feed: StockFeed,
    query: String,
    quotes: Map<String, Quote>,
    history: Map<String, List<Close>>,
    colors: StockColors,
    symbol: String,
    onSelect: (String) -> Unit,
    onTap: (Stock) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val matches = searchStocks(query)
    var lookup by remember(query) { mutableStateOf<Lookup>(Lookup.Idle) }
    val found = (lookup as? Lookup.Found)?.stock

    if (matches.isNotEmpty()) StockList(matches, quotes, history, colors, symbol, onTap)
    (found ?: matches.find { it.symbol == symbol })?.let {
        StockPanel(it, quotes[it.symbol], history[it.symbol].orEmpty(), colors)
    }
    if (found == null) {
        Text(
            when (val state = lookup) {
                Lookup.Running -> "搜尋中…"
                is Lookup.Failed -> state.reason
                else -> "搜尋全球市場「${query.trim()}」"
            },
            color = if (lookup == Lookup.Idle) colors.accent else colors.muted,
            fontSize = 14.sp,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = lookup != Lookup.Running) {
                    focus.clearFocus()
                    lookup = Lookup.Running
                    scope.launch {
                        lookup = try {
                            feed.lookUp(query)?.let { Lookup.Found(it) }
                                ?: Lookup.Failed("找不到「${query.trim()}」，請改用股票代號，例如 AAPL 或 7203.T")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Lookup.Failed("連不上報價來源，點一下再試")
                        }
                    }
                }
                .padding(horizontal = 24.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun IndexCard(
    stock: Stock,
    quote: Quote?,
    colors: StockColors,
    selected: Boolean,
    modifier: Modifier,
    onTap: () -> Unit,
) = Column(
    modifier
        .fillMaxHeight()
        .clip(CARD)
        .background(colors.card)
        .border(1.dp, if (selected) colors.accent else colors.line, CARD)
        .clickable(onClick = onTap)
        .padding(horizontal = 10.dp, vertical = 11.dp),
    verticalArrangement = Arrangement.spacedBy(3.dp),
) {
    val color = colors.trend(quote?.change ?: 0.0)
    Text(stock.name, color = colors.muted, fontSize = 13.sp)
    Text(quote?.price?.let(stock::format) ?: "—", color = color, fontSize = 17.sp, style = numbers, maxLines = 1)
    if (quote != null) {
        val arrow = if (quote.change > 0) "▲ " else if (quote.change < 0) "▼ " else ""
        Text(
            "$arrow${stock.format(abs(quote.change))}\n(${quote.percent.percent()})",
            color = color,
            fontSize = 13.sp,
            style = numbers,
        )
    }
}

@Composable
private fun SectionTitle(title: String, note: String, colors: StockColors, modifier: Modifier = Modifier) = Row(
    modifier.padding(horizontal = 14.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
) {
    Text(title, color = colors.ink, fontSize = 15.sp, modifier = Modifier.alignByBaseline())
    Text(note, color = colors.muted, fontSize = 13.sp, modifier = Modifier.alignByBaseline())
}

@Composable
private fun GlobalMarkets(
    quotes: Map<String, Quote>,
    history: Map<String, List<Close>>,
    colors: StockColors,
    symbol: String,
    showAll: Boolean,
    onShowAll: () -> Unit,
    onTap: (Stock) -> Unit,
) = Column(
    Modifier
        .padding(horizontal = 10.dp)
        .background(colors.card, CARD)
        .border(1.dp, colors.line, CARD)
        .padding(vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    SectionTitle("全球市場", "匯率・期貨・商品・利率（近 1 月走勢）", colors)
    Text(
        if (showAll) "收合" else "查看全部 →",
        color = colors.ink,
        fontSize = 14.sp,
        modifier = Modifier
            .align(Alignment.End)
            .padding(end = 14.dp)
            .clip(INNER)
            .background(colors.inner)
            .border(1.dp, colors.line, INNER)
            .clickable(onClick = onShowAll)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
    (if (showAll) GLOBAL else GLOBAL.take(PREVIEW)).chunked(2).forEach { pair ->
        Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { stock ->
                GlobalCard(
                    stock, quotes[stock.symbol], history[stock.symbol].orEmpty(), colors,
                    stock.symbol == symbol, Modifier.weight(1f),
                ) { onTap(stock) }
            }
        }
    }
}

/** 漲跌幅和虛線都以一個月前為準。 */
@Composable
private fun GlobalCard(
    stock: Stock,
    quote: Quote?,
    closes: List<Close>,
    colors: StockColors,
    selected: Boolean,
    modifier: Modifier,
    onTap: () -> Unit,
) = Column(
    modifier
        .clip(INNER)
        .background(colors.inner)
        .border(1.dp, if (selected) colors.accent else colors.line, INNER)
        .clickable(onClick = onTap)
        .padding(10.dp),
) {
    val month = monthPercent(closes)
    val color = colors.trend(month ?: 0.0)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stock.name,
            color = colors.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(month?.percent() ?: "—", color = color, fontSize = 14.sp, style = numbers, maxLines = 1)
    }
    Text(
        quote?.price?.let(stock::format) ?: "—",
        color = color,
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        style = numbers,
        maxLines = 1,
        modifier = Modifier.padding(vertical = 4.dp),
    )
    Canvas(Modifier.fillMaxWidth().height(42.dp)) {
        val points = points(closes.map { it.price }, inset = 2.dp.toPx())
        if (points.size < 2) return@Canvas
        val line = linePath(points)
        val area = Path().apply {
            addPath(line)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(area, color.copy(alpha = 0.12f))
        val start = points.first().y
        drawLine(
            colors.muted, Offset(0f, start), Offset(size.width, start), 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())),
        )
        drawPath(line, color, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
    }
}
