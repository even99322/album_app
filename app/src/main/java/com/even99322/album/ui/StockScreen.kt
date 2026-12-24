package com.even99322.album.ui

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.even99322.album.AppLock
import com.even99322.album.stock.Close
import com.even99322.album.stock.Quote
import com.even99322.album.stock.Stock
import com.even99322.album.stock.StockFeed
import com.even99322.album.stock.WATCHLIST
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** 台股慣例：紅漲綠跌。數字旁一律有正負號或箭頭，不只靠顏色分辨。 */
class StockColors(dark: Boolean) {
    val background = if (dark) Color.Black else Color(0xFFF2F2F7)
    val card = if (dark) Color(0xFF1C1C1E) else Color.White
    val line = if (dark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)
    val ink = if (dark) Color.White else Color(0xFF111114)
    val muted = if (dark) Color(0xFF9A9AA2) else Color(0xFF6A6A70)
    private val up = if (dark) Color(0xFFFF6961) else Color(0xFFD0342C)
    private val down = if (dark) Color(0xFF3DD07F) else Color(0xFF17804A)

    fun trend(change: Double) = if (change > 0) up else if (change < 0) down else muted
    fun badge(change: Double) =
        if (change > 0) Color(0xFFD0342C) else if (change < 0) Color(0xFF17804A) else Color(0xFF6A6A70)
}

private val today = DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.TAIWAN)
private val shortDate = DateTimeFormatter.ofPattern("M/d")

fun Double.price(): String = String.format(Locale.US, "%,.2f", this)
private fun Double.signed(): String = String.format(Locale.US, "%+,.2f", this)

@Composable
fun StockScreen(feed: StockFeed, lock: AppLock) {
    val context = LocalContext.current
    val colors = StockColors(isSystemInDarkTheme())
    val quotes by feed.quotes.collectAsStateWithLifecycle()
    val history by feed.history.collectAsStateWithLifecycle()
    var symbol by rememberSaveable { mutableStateOf(WATCHLIST.first().symbol) }
    val selected = WATCHLIST.first { it.symbol == symbol }
    KeepUpdated(feed) { WATCHLIST.first { it.symbol == symbol } }

    Column(
        Modifier.fillMaxSize().background(colors.background).verticalScroll(rememberScrollState()).safeDrawingPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                "股市",
                color = colors.ink,
                fontSize = 28.sp,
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
            Text(
                today.format(LocalDate.now(StockFeed.TAIPEI)),
                color = colors.muted,
                fontSize = 14.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f).padding(bottom = 4.dp),
            )
        }
        StockPanel(selected, quotes[symbol], history[symbol].orEmpty(), colors)
        StockList(quotes, history, colors, selected = symbol) { stock ->
            symbol = stock.symbol
            lock.tap(stock.symbol)?.let { lock.requestOpen(context, it) }
        }
        val updated = quotes[symbol]?.let { "${shortDate.format(it.date)} ${it.time}　" }.orEmpty()
        Text(
            "${updated}資料來源：臺灣證券交易所",
            color = colors.muted,
            fontSize = 11.sp,
            modifier = Modifier.padding(16.dp),
        )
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
    quotes: Map<String, Quote>,
    history: Map<String, List<Close>>,
    colors: StockColors,
    selected: String?,
    onTap: (Stock) -> Unit,
) = Column(Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(14.dp)).background(colors.card)) {
    WATCHLIST.forEachIndexed { index, stock ->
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
                Text(stock.name, color = colors.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, style = tight)
                Text(if (stock.isIndex) "TWSE" else stock.symbol, color = colors.muted, fontSize = 11.sp, style = tight)
            }
            Sparkline(
                history[stock.symbol].orEmpty().with(quote).map { it.price },
                colors.trend(quote?.change ?: 0.0),
                Modifier.width(56.dp).height(24.dp),
            )
            Text(
                quote?.price?.price() ?: "—",
                color = colors.ink,
                fontSize = 15.sp,
                textAlign = TextAlign.End,
                style = numbers,
                modifier = Modifier.width(92.dp),
            )
            Text(
                quote?.percent?.let { "${it.signed()}%" } ?: "—",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                style = numbers,
                modifier = Modifier
                    .padding(start = 10.dp)
                    .width(70.dp)
                    .background(colors.badge(quote?.change ?: 0.0), RoundedCornerShape(6.dp))
                    .padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun StockPanel(stock: Stock, quote: Quote?, history: List<Close>, colors: StockColors) {
    val closes = history.with(quote)
    var pointed by remember(stock) { mutableStateOf<Int?>(null) }
    val point = pointed?.let { closes.getOrNull(it) }

    Column(
        Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.card)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stock.name, color = colors.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (!stock.isIndex) Text(stock.symbol, color = colors.muted, fontSize = 13.sp)
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                quote?.price?.price() ?: "—",
                color = colors.ink,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                style = numbers,
            )
            if (quote != null) {
                val arrow = if (quote.change > 0) "▲" else if (quote.change < 0) "▼" else ""
                Text(
                    "$arrow ${abs(quote.change).price()} (${quote.percent.signed()}%)",
                    color = colors.trend(quote.change),
                    fontSize = 14.sp,
                    style = numbers,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
        Text(
            if (point != null) "${shortDate.format(point.date)} 收盤 ${point.price.price()}" else "近一個月收盤",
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
                Text(closes.maxOfOrNull { it.price }?.price().orEmpty(), color = colors.muted, fontSize = 10.sp, style = numbers)
                Text(closes.minOfOrNull { it.price }?.price().orEmpty(), color = colors.muted, fontSize = 10.sp, style = numbers)
            }
        }
        Row(Modifier.fillMaxWidth().padding(end = 66.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(closes.firstOrNull()?.let { shortDate.format(it.date) }.orEmpty(), color = colors.muted, fontSize = 10.sp)
            Text(closes.lastOrNull()?.let { shortDate.format(it.date) }.orEmpty(), color = colors.muted, fontSize = 10.sp)
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Stat("開盤", quote?.open?.price(), colors, Modifier.weight(1f))
            Stat("最高", quote?.high?.price(), colors, Modifier.weight(1f))
            Stat("最低", quote?.low?.price(), colors, Modifier.weight(1f))
            Stat("昨收", quote?.previous?.price(), colors, Modifier.weight(1f))
            if (!stock.isIndex) Stat("張數", quote?.volume?.let { "%,d".format(it) }, colors, Modifier.weight(1f))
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

private fun DrawScope.points(prices: List<Double>, inset: Float): List<Offset> {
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

private fun linePath(points: List<Offset>) = Path().apply {
    moveTo(points.first().x, points.first().y)
    points.drop(1).forEach { lineTo(it.x, it.y) }
}

/** 每日收盤資料要到下午才有當天的，先用目前報價補上最後一點。 */
private fun List<Close>.with(quote: Quote?): List<Close> =
    if (quote == null || isEmpty() || last().date > quote.date) this
    else (filter { it.date != quote.date } + Close(quote.date, quote.price)).takeLast(StockFeed.MONTH)

private val tight = TextStyle(lineHeight = 16.sp)
private val numbers = TextStyle(fontFeatureSettings = "tnum")
