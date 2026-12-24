package com.even99322.album.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.even99322.album.AppLock
import com.even99322.album.stock.ALL_STOCKS
import com.even99322.album.stock.Close
import com.even99322.album.stock.Quote
import com.even99322.album.stock.Source
import com.even99322.album.stock.Stock
import com.even99322.album.stock.StockFeed
import com.even99322.album.stock.TAIEX
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** 深藍底的看盤配色，不跟著系統的淺色模式變。數字旁一律有正負號或箭頭，不只靠顏色分辨。 */
class StockColors(redUp: Boolean) {
    val background = Color(0xFF0F1420)
    val card = Color(0xFF151B28)
    val inner = Color(0xFF1B2333)
    val line = Color(0xFF273046)
    val ink = Color(0xFFE6E9F0)
    val muted = Color(0xFF8A94A8)
    val accent = Color(0xFF4EA1FF)
    private val red = Color(0xFFF0475A)
    private val green = Color(0xFF22B07D)
    private val up = if (redUp) red else green
    private val down = if (redUp) green else red

    fun trend(change: Double) = if (change > 0) up else if (change < 0) down else muted
}

private val shortDate = DateTimeFormatter.ofPattern("M/d")

private fun Double.fixed(digits: Int): String = String.format(Locale.US, "%,.${digits}f", this)
fun Stock.format(price: Double): String = price.fixed(digits)
fun Double.percent(): String = String.format(Locale.US, "%+,.2f%%", this)

private enum class StockTab(val icon: String, val label: String) {
    MARKET("📈", "市場"),
    SECTORS("🧭", "板塊"),
    QUANT("🧮", "量化"),
    ACCOUNT("💼", "帳戶"),
    REPLAY("⏪", "回放"),
    LEARN("📘", "學習"),
    SETTINGS("⚙️", "設定"),
}

@Composable
fun StockScreen(feed: StockFeed, lock: AppLock) {
    val redUp by feed.redUp.collectAsStateWithLifecycle()
    val colors = StockColors(redUp)
    var tab by rememberSaveable { mutableStateOf(StockTab.MARKET) }
    // 空字串代表還沒點過，圖表先顯示大盤
    var symbol by rememberSaveable { mutableStateOf("") }
    DarkSystemBars()
    KeepUpdated(feed) { ALL_STOCKS.find { it.symbol == symbol } ?: TAIEX }
    BackHandler(enabled = tab != StockTab.MARKET) { tab = StockTab.MARKET }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)),
    ) {
        Box(Modifier.weight(1f).fillMaxWidth().background(colors.background)) {
            when (tab) {
                StockTab.MARKET -> MarketTab(feed, lock, colors, symbol) { symbol = it }
                StockTab.SECTORS -> SectorsTab(feed, colors)
                StockTab.QUANT -> QuantTab(feed, colors)
                StockTab.ACCOUNT -> AccountTab(colors)
                StockTab.REPLAY -> ReplayTab(feed, colors)
                StockTab.LEARN -> LearnTab(colors)
                StockTab.SETTINGS -> SettingsTab(feed, colors)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
        Row(Modifier.fillMaxWidth().background(colors.card).padding(4.dp)) {
            StockTab.entries.forEach { item ->
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (item == tab) colors.inner else Color.Transparent)
                        .selectable(item == tab, role = Role.Tab) { tab = item }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(item.icon, fontSize = 20.sp, modifier = Modifier.clearAndSetSemantics { })
                    Text(
                        item.label,
                        color = if (item == tab) colors.ink else colors.muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

/** 底色固定是深色，狀態列圖示要跟著用淺色；離開時還原。 */
@Composable
fun DarkSystemBars() {
    val window = (LocalView.current.context as? Activity)?.window ?: return
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        val status = bars.isAppearanceLightStatusBars
        val navigation = bars.isAppearanceLightNavigationBars
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            bars.isAppearanceLightStatusBars = status
            bars.isAppearanceLightNavigationBars = navigation
        }
    }
}

/** 只有畫面在前景時才更新報價。 */
@Composable
fun KeepUpdated(feed: StockFeed, selected: () -> Stock) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(feed, owner) {
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { feed.run(selected) }
    }
}

@Composable
fun StockList(
    stocks: List<Stock>,
    quotes: Map<String, Quote>,
    history: Map<String, List<Close>>,
    colors: StockColors,
    selected: String?,
    onTap: (Stock) -> Unit,
) = Column(
    Modifier
        .padding(horizontal = 10.dp)
        .clip(RoundedCornerShape(12.dp))
        .background(colors.card)
        .border(1.dp, colors.line, RoundedCornerShape(12.dp)),
) {
    stocks.forEachIndexed { index, stock ->
        if (index > 0) Box(Modifier.fillMaxWidth().padding(start = 16.dp).height(1.dp).background(colors.line))
        val quote = quotes[stock.symbol]
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (stock.symbol == selected) colors.line else Color.Transparent)
                .clickable { onTap(stock) }
                .height(46.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stock.name, color = colors.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, style = tight,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(stock.label, color = colors.muted, fontSize = 11.sp, style = tight)
            }
            Sparkline(
                history[stock.symbol].orEmpty().with(quote).map { it.price },
                colors.trend(quote?.change ?: 0.0),
                Modifier.width(56.dp).height(24.dp),
            )
            Text(
                quote?.price?.let(stock::format) ?: "—",
                color = colors.ink,
                fontSize = 15.sp,
                textAlign = TextAlign.End,
                style = numbers,
                modifier = Modifier.width(92.dp),
            )
            Text(
                quote?.percent?.percent() ?: "—",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                style = numbers,
                modifier = Modifier
                    .padding(start = 10.dp)
                    .width(72.dp)
                    .background(colors.trend(quote?.change ?: 0.0).copy(alpha = 0.3f), RoundedCornerShape(6.dp))
                    .padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
fun StockPanel(stock: Stock, quote: Quote?, history: List<Close>, colors: StockColors) {
    val closes = history.with(quote)
    var pointed by remember(stock) { mutableStateOf<Int?>(null) }
    val point = pointed?.let { closes.getOrNull(it) }

    Column(
        Modifier
            .padding(horizontal = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.card)
            .border(1.dp, colors.line, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stock.name, color = colors.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(stock.label, color = colors.muted, fontSize = 13.sp)
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                quote?.price?.let(stock::format) ?: "—",
                color = colors.ink,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                style = numbers,
            )
            if (quote != null) {
                val arrow = if (quote.change > 0) "▲" else if (quote.change < 0) "▼" else ""
                Text(
                    "$arrow ${stock.format(abs(quote.change))} (${quote.percent.percent()})",
                    color = colors.trend(quote.change),
                    fontSize = 14.sp,
                    style = numbers,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
        Text(
            if (point != null) "${shortDate.format(point.date)} 收盤 ${stock.format(point.price)}" else "近一個月收盤",
            color = if (point != null) colors.ink else colors.muted,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 6.dp),
        )
        Row(Modifier.fillMaxWidth().height(104.dp).padding(top = 4.dp)) {
            PriceChart(
                closes.map { it.price }, pointed, colors, colors.trend(quote?.change ?: 0.0),
                Modifier.weight(1f).fillMaxHeight(),
            ) { pointed = it }
            Column(
                Modifier.width(66.dp).fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End,
            ) {
                Text(closes.maxOfOrNull { it.price }?.let(stock::format).orEmpty(), color = colors.muted, fontSize = 10.sp, style = numbers)
                Text(closes.minOfOrNull { it.price }?.let(stock::format).orEmpty(), color = colors.muted, fontSize = 10.sp, style = numbers)
            }
        }
        Row(Modifier.fillMaxWidth().padding(end = 66.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(closes.firstOrNull()?.let { shortDate.format(it.date) }.orEmpty(), color = colors.muted, fontSize = 10.sp)
            Text(closes.lastOrNull()?.let { shortDate.format(it.date) }.orEmpty(), color = colors.muted, fontSize = 10.sp)
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Stat("開盤", quote?.open?.let(stock::format), colors, Modifier.weight(1f))
            Stat("最高", quote?.high?.let(stock::format), colors, Modifier.weight(1f))
            Stat("最低", quote?.low?.let(stock::format), colors, Modifier.weight(1f))
            Stat("昨收", quote?.previous?.let(stock::format), colors, Modifier.weight(1f))
            if (stock.source == Source.TWSE && !stock.isIndex) Stat("張數", quote?.volume?.let { "%,d".format(it) }, colors, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Stat(label: String, value: String?, colors: StockColors, modifier: Modifier) = Column(modifier) {
    Text(label, color = colors.muted, fontSize = 10.sp, style = tight)
    Text(value ?: "—", color = colors.ink, fontSize = 12.sp, style = numbers, maxLines = 1)
}

/** 手指在圖上左右滑動，可以看每一天的收盤價。 */
@Composable
private fun PriceChart(
    prices: List<Double>,
    pointed: Int?,
    colors: StockColors,
    color: Color,
    modifier: Modifier,
    onPoint: (Int?) -> Unit,
) = Canvas(
    modifier
        .semantics { contentDescription = "近一個月收盤走勢圖" }
        .pointerInput(prices.size) {
            fun point(x: Float) {
                if (prices.size > 1) {
                    onPoint((x / size.width * (prices.size - 1) + 0.5f).toInt().coerceIn(prices.indices))
                }
            }
            detectHorizontalDragGestures(
                onDragStart = { point(it.x) },
                onDragEnd = { onPoint(null) },
                onDragCancel = { onPoint(null) },
            ) { change, _ -> point(change.position.x) }
        },
) {
    drawLine(colors.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
    val points = points(prices, inset = 4.dp.toPx())
    if (points.size < 2) return@Canvas
    val line = linePath(points)
    val area = Path().apply {
        addPath(line)
        lineTo(points.last().x, size.height)
        lineTo(points.first().x, size.height)
        close()
    }
    drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.22f), color.copy(alpha = 0f))))
    drawPath(line, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    pointed?.let { points.getOrNull(it) }?.let { at ->
        drawLine(colors.muted, Offset(at.x, 0f), Offset(at.x, size.height), 1.dp.toPx())
        drawCircle(colors.card, 6.dp.toPx(), at)
        drawCircle(color, 4.dp.toPx(), at)
    }
}

@Composable
private fun Sparkline(prices: List<Double>, color: Color, modifier: Modifier) = Canvas(modifier) {
    val points = points(prices, inset = 2.dp.toPx())
    if (points.size < 2) return@Canvas
    drawPath(linePath(points), color, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

fun DrawScope.points(prices: List<Double>, inset: Float): List<Offset> {
    if (prices.size < 2) return emptyList()
    val low = prices.min()
    val range = (prices.max() - low).takeIf { it > 0 } ?: 1.0
    return prices.mapIndexed { i, price ->
        Offset(
            size.width * i / (prices.size - 1),
            inset + ((1 - (price - low) / range) * (size.height - inset * 2)).toFloat(),
        )
    }
}

fun linePath(points: List<Offset>) = Path().apply {
    moveTo(points.first().x, points.first().y)
    points.drop(1).forEach { lineTo(it.x, it.y) }
}

/** 每日收盤資料要到下午才有當天的，先用目前報價補上最後一點。 */
fun List<Close>.with(quote: Quote?): List<Close> =
    if (quote == null || isEmpty() || last().date > quote.date) this
    else (filter { it.date != quote.date } + Close(quote.date, quote.price)).takeLast(StockFeed.MONTH)

private val tight = TextStyle(lineHeight = 16.sp)
val numbers = TextStyle(fontFeatureSettings = "tnum")
