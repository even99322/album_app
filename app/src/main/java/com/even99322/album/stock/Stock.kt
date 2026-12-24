package com.even99322.album.stock

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.sqrt

enum class Source { TWSE, YAHOO, TAIFEX }

/** [symbol] 是資料來源用的代號；證交所大盤是 t00。 */
data class Stock(
    val symbol: String,
    val name: String,
    val source: Source = Source.TWSE,
    /** 價格顯示到小數第幾位。 */
    val digits: Int = 2,
    /** 台股的類股，「板塊」分頁用。 */
    val sector: String? = null,
) {
    val isIndex: Boolean get() = symbol == "t00"

    /** 給人看的代號。 */
    val label: String
        get() = when {
            isIndex -> "TWSE"
            source == Source.TAIFEX -> "TAIFEX"
            else -> symbol.removePrefix("^").substringBefore("=")
        }
}

/*
 * 開啟順序記的是代號，所以下面三份清單只能增加，不能移除已經發布過的項目。
 */

val TAIEX = Stock("t00", "台灣加權指數")

val WATCHLIST = listOf(
    TAIEX,
    Stock("2330", "台積電", sector = "半導體"),
    Stock("2317", "鴻海", sector = "電子代工"),
    Stock("2454", "聯發科", sector = "半導體"),
    Stock("2308", "台達電", sector = "電子零組件"),
    Stock("2382", "廣達", sector = "電子代工"),
    Stock("2412", "中華電", sector = "通信網路"),
    Stock("2881", "富邦金", sector = "金融保險"),
    Stock("2603", "長榮", sector = "航運"),
    Stock("0050", "元大台灣50", sector = "ETF"),
)

/** 市場畫面最上方的三張卡片。 */
val INDICES = listOf(
    TAIEX,
    Stock("^GSPC", "S&P 500 指數", Source.YAHOO),
    Stock("^IXIC", "那斯達克綜合指數", Source.YAHOO),
)

/** 「全球市場」的卡片；沒按「查看全部」時只顯示前面幾張。 */
val GLOBAL = listOf(
    Stock("TX", "台指期 日盤", Source.TAIFEX, digits = 0),
    Stock("TWD=X", "美元", Source.YAHOO, digits = 3),
    Stock("JPYTWD=X", "日圓", Source.YAHOO, digits = 4),
    Stock("^N225", "日本 日經225", Source.YAHOO),
    Stock("^HSI", "香港 恆生指數", Source.YAHOO),
    Stock("^STOXX50E", "歐元區 STOXX 50", Source.YAHOO),
    Stock("GC=F", "黃金", Source.YAHOO),
    Stock("^TNX", "美國10年債殖利率", Source.YAHOO, digits = 3),
    Stock("EURTWD=X", "歐元", Source.YAHOO, digits = 3),
    Stock("CNYTWD=X", "人民幣", Source.YAHOO, digits = 4),
    Stock("^DJI", "美國 道瓊工業", Source.YAHOO),
    Stock("^SOX", "費城半導體", Source.YAHOO),
    Stock("^KS11", "韓國 KOSPI", Source.YAHOO),
    Stock("NQ=F", "那斯達克期貨", Source.YAHOO),
    Stock("CL=F", "原油", Source.YAHOO),
    Stock("SI=F", "白銀", Source.YAHOO),
)

/** 可以用在開啟順序裡的全部項目。 */
val ALL_STOCKS = (WATCHLIST + INDICES + GLOBAL).distinct()

/** 搜尋時可以用中文名稱找到的其他股票。 */
private val ALIASES = mapOf(
    "蘋果" to "AAPL", "輝達" to "NVDA", "微軟" to "MSFT", "特斯拉" to "TSLA", "亞馬遜" to "AMZN",
    "谷歌" to "GOOGL", "台積電ADR" to "TSM", "豐田" to "7203.T", "索尼" to "6758.T", "任天堂" to "7974.T",
    "三星電子" to "005930.KS", "騰訊" to "0700.HK", "阿里巴巴" to "9988.HK",
)

/** 清單裡名稱或代號符合的項目。 */
fun searchStocks(query: String): List<Stock> = query.trim().let { q ->
    if (q.isEmpty()) emptyList()
    else ALL_STOCKS.filter { it.name.contains(q, ignoreCase = true) || it.label.contains(q, ignoreCase = true) }
}

/** 清單裡沒有時，換算成 Yahoo 的代號；看不出是哪一檔就回傳 null。 */
fun yahooSymbol(query: String): String? {
    val q = query.trim()
    ALIASES[q]?.let { return it }
    val code = q.uppercase()
    return when {
        !code.matches(Regex("[A-Z0-9.^=-]{1,12}")) -> null
        code.matches(Regex("\\d{4,6}[A-Z]?")) -> "$code.TW"
        else -> code
    }
}

data class Quote(
    val date: LocalDate,
    val time: String,
    val price: Double,
    val previous: Double,
    val open: Double?,
    val high: Double?,
    val low: Double?,
    /** 成交張數；只有台股有。 */
    val volume: Long?,
) {
    val change: Double get() = price - previous
    val percent: Double get() = change / previous * 100
}

/** 某一天的收盤價。 */
data class Close(val date: LocalDate, val price: Double)

/** 由近一個月收盤算出的簡單指標；[bullish] 是五日均線在二十日均線之上。 */
data class Stats(val monthPercent: Double, val volatility: Double, val bullish: Boolean)

/** 從第一天到最後一天的漲跌幅；資料不足時為 null。 */
fun monthPercent(closes: List<Close>): Double? =
    if (closes.size < 2) null else (closes.last().price / closes.first().price - 1) * 100

fun statsOf(closes: List<Close>): Stats? {
    if (closes.size < 15) return null
    val prices = closes.map { it.price }
    val returns = prices.zipWithNext { a, b -> b / a - 1 }
    val mean = returns.average()
    val deviation = sqrt(returns.sumOf { (it - mean) * (it - mean) } / (returns.size - 1))
    return Stats(
        monthPercent = monthPercent(closes)!!,
        // 換算成一年（約 252 個交易日）
        volatility = deviation * sqrt(252.0) * 100,
        bullish = prices.takeLast(5).average() > prices.takeLast(20).average(),
    )
}

/** 解析證交所即時報價；還沒有資料的股票會略過。 */
fun parseQuotes(json: String): Map<String, Quote> = buildMap {
    val items = JSONObject(json).optJSONArray("msgArray") ?: return@buildMap
    for (i in 0 until items.length()) {
        val item = items.getJSONObject(i)
        val previous = item.price("y") ?: continue
        val day = item.optString("d").takeIf { it.length == 8 } ?: continue
        put(
            item.getString("c"),
            Quote(
                date = LocalDate.of(day.take(4).toInt(), day.substring(4, 6).toInt(), day.takeLast(2).toInt()),
                time = item.optString("t").take(5),
                // 盤中兩筆成交之間 z 會是「-」，改用目前最好的買價或賣價
                price = item.price("z") ?: item.price("b") ?: item.price("a") ?: previous,
                previous = previous,
                open = item.price("o"),
                high = item.price("h"),
                low = item.price("l"),
                volume = item.optString("v").toLongOrNull(),
            ),
        )
    }
}

/** 解析證交所的單月每日資料；[column] 是收盤價所在的欄位。 */
fun parseMonth(json: String, column: Int): List<Close> {
    val rows = JSONObject(json).optJSONArray("data") ?: JSONArray()
    return (0 until rows.length()).mapNotNull { i ->
        val row = rows.getJSONArray(i)
        val (year, month, day) = row.getString(0).trim().split("/").map { it.toInt() }
        val price = row.getString(column).replace(",", "").toDoubleOrNull() ?: return@mapNotNull null
        Close(LocalDate.of(year + 1911, month, day), price)
    }
}

/** 一次就抓到報價和近一個月走勢的來源。 */
data class Snapshot(val quote: Quote, val closes: List<Close>, val name: String? = null)

/** 解析 Yahoo Finance 的單月日線。 */
fun parseYahoo(json: String): Snapshot? {
    val result = JSONObject(json).optJSONObject("chart")?.optJSONArray("result")?.optJSONObject(0) ?: return null
    val meta = result.getJSONObject("meta")
    val price = meta.optDouble("regularMarketPrice").takeIf { it.isFinite() } ?: return null
    val offset = ZoneOffset.ofTotalSeconds(meta.optInt("gmtoffset"))
    fun time(seconds: Long) = Instant.ofEpochSecond(seconds).atOffset(offset)
    val now = time(meta.getLong("regularMarketTime"))

    val days = result.optJSONArray("timestamp") ?: JSONArray()
    val bars = result.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0)
    fun bar(key: String, i: Int) = bars?.optJSONArray(key)?.optDouble(i)?.takeIf { it.isFinite() }
    val history = (0 until days.length())
        .mapNotNull { i -> bar("close", i)?.let { Close(time(days.getLong(i)).toLocalDate(), it) } }
        .filter { it.date < now.toLocalDate() }
        .distinctBy { it.date }
    val last = days.length() - 1

    return Snapshot(
        Quote(
            date = now.toLocalDate(),
            time = now.toLocalTime().toString().take(5),
            price = price,
            // chartPreviousClose 是一個月前的價格，所以昨收要從日線找
            previous = history.lastOrNull()?.price ?: price,
            open = bar("open", last),
            high = meta.optDouble("regularMarketDayHigh").takeIf { it.isFinite() },
            low = meta.optDouble("regularMarketDayLow").takeIf { it.isFinite() },
            volume = null,
        ),
        history + Close(now.toLocalDate(), price),
        name = meta.optString("shortName").ifEmpty { null },
    )
}

/** 解析期交所每日行情 CSV；每天取一般交易時段最近月份的契約。 */
fun parseTaifex(csv: String): Snapshot? {
    val lines = csv.lines().map { line -> line.split(',').map { it.trim() } }
    val header = lines.firstOrNull() ?: return null
    fun column(name: String) = header.indexOf(name)
    val date = column("交易日期")
    val month = column("到期月份(週別)")
    val open = column("開盤價")
    val high = column("最高價")
    val low = column("最低價")
    val close = column("收盤價")
    val change = column("漲跌價")
    val session = column("交易時段")
    // 查無資料時回來的是網頁，不是 CSV
    if (minOf(date, month, open, high, low) < 0 || minOf(close, change, session) < 0) return null

    val days = lines.drop(1)
        .filter { it.size > session && it[session] == "一般" && it[month].matches(Regex("\\d{6}")) }
        .filter { it[close].toDoubleOrNull() != null }
        .groupBy { it[date] }
        .map { (day, rows) ->
            val (y, m, d) = day.split('/').map { it.toInt() }
            LocalDate.of(y, m, d) to rows.minBy { it[month] }
        }
        .sortedBy { it.first }
    val (day, row) = days.lastOrNull() ?: return null
    val price = row[close].toDouble()
    return Snapshot(
        Quote(
            date = day,
            time = "13:45",
            price = price,
            previous = price - (row[change].toDoubleOrNull() ?: 0.0),
            open = row[open].toDoubleOrNull(),
            high = row[high].toDoubleOrNull(),
            low = row[low].toDoubleOrNull(),
            volume = null,
        ),
        days.map { Close(it.first, it.second[close].toDouble()) },
    )
}

/** 欄位可能是單一價格，也可能是用底線隔開的五檔報價。 */
private fun JSONObject.price(key: String): Double? =
    optString(key).substringBefore('_').toDoubleOrNull()?.takeIf { it > 0 }
