package com.even99322.album.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.even99322.album.stock.ALL_STOCKS
import com.even99322.album.stock.StockFeed
import com.even99322.album.stock.TAIEX
import com.even99322.album.stock.WATCHLIST
import com.even99322.album.stock.statsOf
import java.time.format.DateTimeFormatter

@Composable
private fun TabPage(title: String, colors: StockColors, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
) {
    Text(title, color = colors.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    content()
}

@Composable
private fun Panel(colors: StockColors, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier
        .fillMaxWidth()
        .background(colors.card, RoundedCornerShape(12.dp))
        .border(1.dp, colors.line, RoundedCornerShape(12.dp))
        .padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
    content = content,
)

@Composable
private fun Note(text: String, colors: StockColors) = Text(text, color = colors.muted, fontSize = 13.sp)

/** 名稱靠左，其餘欄位固定寬度靠右對齊。 */
@Composable
private fun TableRow(name: String, colors: StockColors, vararg cells: Pair<String, Color>, width: Dp = 76.dp) = Row(
    Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(
        name, color = colors.ink, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
    )
    cells.forEach { (text, color) ->
        Text(
            text, color = color, fontSize = 14.sp, style = numbers, textAlign = TextAlign.End, maxLines = 1,
            modifier = Modifier.width(width),
        )
    }
}

@Composable
fun SectorsTab(feed: StockFeed, colors: StockColors) = TabPage("板塊", colors) {
    val quotes by feed.quotes.collectAsStateWithLifecycle()
    Note("自選股依類股分組，平均為今日漲跌幅。", colors)
    WATCHLIST.filter { it.sector != null }.groupBy { it.sector!! }
        .map { (sector, stocks) -> Triple(sector, stocks, stocks.mapNotNull { quotes[it.symbol]?.percent }) }
        .sortedByDescending { (_, _, changes) -> if (changes.isEmpty()) 0.0 else changes.average() }
        .forEach { (sector, stocks, changes) ->
            Panel(colors) {
                val average = changes.takeIf { it.isNotEmpty() }?.average()
                Row {
                    Text(
                        sector, color = colors.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        average?.percent() ?: "—", color = colors.trend(average ?: 0.0), fontSize = 16.sp,
                        fontWeight = FontWeight.Bold, style = numbers,
                    )
                }
                stocks.forEach { stock ->
                    val quote = quotes[stock.symbol]
                    val color = colors.trend(quote?.change ?: 0.0)
                    TableRow(
                        stock.name, colors,
                        (quote?.price?.let(stock::format) ?: "—") to color,
                        (quote?.percent?.percent() ?: "—") to color,
                        width = 84.dp,
                    )
                }
            }
        }
}

@Composable
fun QuantTab(feed: StockFeed, colors: StockColors) = TabPage("量化", colors) {
    val history by feed.history.collectAsStateWithLifecycle()
    val rows = ALL_STOCKS.mapNotNull { stock -> statsOf(history[stock.symbol].orEmpty())?.let { stock to it } }
        .sortedByDescending { it.second.monthPercent }
    Panel(colors) {
        TableRow("近 1 月", colors, "漲跌幅" to colors.muted, "年化波動" to colors.muted, "均線" to colors.muted)
        if (rows.isEmpty()) Note("正在收集歷史資料…", colors)
        rows.forEach { (stock, stats) ->
            TableRow(
                stock.name, colors,
                stats.monthPercent.percent() to colors.trend(stats.monthPercent),
                "%.1f%%".format(stats.volatility) to colors.ink,
                (if (stats.bullish) "偏多" else "偏空") to colors.trend(if (stats.bullish) 1.0 else -1.0),
            )
        }
    }
    Note("均線：5 日均線高於 20 日均線為偏多，否則為偏空。僅供參考，不是投資建議。", colors)
}

@Composable
fun AccountTab(colors: StockColors) = TabPage("帳戶", colors) {
    Panel(colors) {
        Note("總資產（TWD）", colors)
        Text("0.00", color = colors.ink, fontSize = 30.sp, fontWeight = FontWeight.Bold, style = numbers)
        TableRow("持股市值", colors, "0.00" to colors.ink)
        TableRow("現金", colors, "0.00" to colors.ink)
    }
    Panel(colors) { Note("目前沒有持股。", colors) }
}

private val replayDate = DateTimeFormatter.ofPattern("yyyy/MM/dd")

@Composable
fun ReplayTab(feed: StockFeed, colors: StockColors) = TabPage("回放", colors) {
    val history by feed.history.collectAsStateWithLifecycle()
    val days = history[TAIEX.symbol].orEmpty().map { it.date }
    if (days.size < 2) {
        Panel(colors) { Note("正在收集歷史資料…", colors) }
        return@TabPage
    }
    var position by rememberSaveable { mutableStateOf(1f) }
    val day = days[(position * (days.size - 1) + 0.5f).toInt().coerceIn(days.indices)]
    Panel(colors) {
        Text(day.format(replayDate), color = colors.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Slider(
            position, { position = it }, steps = (days.size - 2).coerceAtLeast(0),
            colors = SliderDefaults.colors(
                thumbColor = colors.accent, activeTrackColor = colors.accent, inactiveTrackColor = colors.line,
                activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
            ),
        )
        Note("拖曳選擇日期，看當天的收盤價。", colors)
    }
    Panel(colors) {
        ALL_STOCKS.forEach { stock ->
            val closes = history[stock.symbol].orEmpty().filter { it.date <= day }
            val last = closes.lastOrNull() ?: return@forEach
            val change = closes.getOrNull(closes.size - 2)?.let { (last.price / it.price - 1) * 100 }
            val color = colors.trend(change ?: 0.0)
            TableRow(stock.name, colors, stock.format(last.price) to color, (change?.percent() ?: "—") to color, width = 84.dp)
        }
    }
}

private val LESSONS = listOf(
    "K 線" to "一根 K 線記錄一段時間的開盤、最高、最低和收盤價。實體是開盤到收盤，上下影線是盤中到過的最高和最低。",
    "成交量" to "一段時間內成交的數量。台股一張是 1,000 股。價格變動時成交量放大，代表參與的人比較多。",
    "移動平均線" to "把最近幾天的收盤價平均後連成線，用來看趨勢。常用的有 5 日、20 日和 60 日。",
    "本益比" to "股價除以每股盈餘。數字越高，代表買進每一元獲利付出的價格越高；不同產業不適合直接比較。",
    "殖利率" to "每股現金股利除以股價。股價下跌時殖利率會變高，所以不能只看殖利率決定買賣。",
    "波動率" to "價格起伏的程度。波動率高代表漲跌都可能比較大，風險也比較高。",
    "ETF" to "追蹤一籃子股票的基金，可以像股票一樣買賣，用來分散單一公司的風險。",
)

@Composable
fun LearnTab(colors: StockColors) = TabPage("學習", colors) {
    LESSONS.forEach { (title, text) ->
        Panel(colors) {
            Text(title, color = colors.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(text, color = colors.muted, fontSize = 14.sp)
        }
    }
}

@Composable
fun SettingsTab(feed: StockFeed, colors: StockColors) = TabPage("設定", colors) {
    val redUp by feed.redUp.collectAsStateWithLifecycle()
    Panel(colors) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("紅漲綠跌", color = colors.ink, fontSize = 16.sp)
                Note("關閉時改為綠漲紅跌", colors)
            }
            Switch(redUp, feed::setRedUp)
        }
    }
    Panel(colors) {
        Text("資料來源", color = colors.ink, fontSize = 16.sp)
        Note("台股：臺灣證券交易所", colors)
        Note("台指期：臺灣期貨交易所，每日收盤後更新", colors)
        Note("其他市場：Yahoo Finance，報價有延遲", colors)
    }
}
