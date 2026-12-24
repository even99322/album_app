package com.even99322.album.stock

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charset
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** 台股來自證交所，台指期來自期交所，其他市場來自 Yahoo Finance；上次的結果留在快取，沒有網路時照樣顯示。 */
class StockFeed(context: Context) {

    private val dir = File(context.cacheDir, "stock")

    private val prefs = context.getSharedPreferences("stock", Context.MODE_PRIVATE)
    private val _redUp = MutableStateFlow(prefs.getBoolean("red_up", true))

    /** 台股慣例紅漲綠跌；關掉就是歐美的綠漲紅跌。 */
    val redUp: StateFlow<Boolean> = _redUp.asStateFlow()

    fun setRedUp(value: Boolean) {
        _redUp.value = value
        prefs.edit().putBoolean("red_up", value).apply()
    }

    private val _quotes = MutableStateFlow<Map<String, Quote>>(emptyMap())
    val quotes: StateFlow<Map<String, Quote>> = _quotes.asStateFlow()

    private val _history = MutableStateFlow<Map<String, List<Close>>>(emptyMap())
    val history: StateFlow<Map<String, List<Close>>> = _history.asStateFlow()

    private val refreshes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** 不等下一輪，馬上重抓。 */
    fun refresh() {
        refreshes.tryEmit(Unit)
    }

    /** 股市畫面顯示期間持續執行；[selected] 是目前圖表上的股票，優先載入。 */
    suspend fun run(selected: () -> Stock) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        if (_quotes.value.isEmpty()) loadCache()
        coroutineScope {
            launch { pollQuotes() }
            launch { pollWorld() }
            launch { fillHistory(selected) }
        }
    }

    private fun loadCache() {
        runCatching { parseQuotes(quotesFile.readText()).let { cached -> _quotes.update { it + cached } } }
        WATCHLIST.forEach { stock ->
            runCatching {
                val closes = historyFile(stock).readLines().map { line ->
                    val (date, price) = line.split(" ")
                    Close(LocalDate.parse(date), price.toDouble())
                }
                _history.update { it + (stock.symbol to closes) }
            }
        }
        WORLD.forEach { stock -> runCatching { publish(stock.symbol, parse(stock, snapshotFile(stock).readText())) } }
    }

    private suspend fun pollQuotes() {
        val channels = WATCHLIST.joinToString("%7C") { "tse_${it.symbol}.tw" }
        while (true) {
            attempt {
                val json = get("https://mis.twse.com.tw/stock/api/getStockInfo.jsp?json=1&delay=0&ex_ch=$channels")
                val latest = parseQuotes(json)
                if (latest.isNotEmpty()) {
                    _quotes.update { it + latest }
                    quotesFile.writeText(json)
                }
            }
            waitFor(if (marketOpen()) 15_000 else 120_000)
        }
    }

    /** 這些來源本來就有延遲，幾分鐘更新一次就夠。 */
    private suspend fun pollWorld() {
        while (true) {
            _refreshing.value = true
            var failures = 0
            try {
                for (stock in WORLD) {
                    val done = attempt {
                        val text = download(stock)
                        publish(stock.symbol, parse(stock, text))
                        snapshotFile(stock).writeText(text)
                    }
                    failures = if (done) 0 else failures + 1
                    // 多半是沒有網路，不必每一檔都等到逾時
                    if (failures == 3) break
                    delay(200)
                }
            } finally {
                _refreshing.value = false
            }
            waitFor(if (failures == 3) 30_000 else 300_000)
        }
    }

    /** 搜尋清單以外的股票；找不到時回傳 null，連不上網路時丟出例外。 */
    suspend fun lookUp(query: String): Stock? = withContext(Dispatchers.IO) {
        val symbol = yahooSymbol(query) ?: return@withContext null
        // 台股分上市（.TW）和上櫃（.TWO）
        val candidates = if (symbol.endsWith(".TW")) listOf(symbol, symbol + "O") else listOf(symbol)
        candidates.firstNotNullOfOrNull { candidate ->
            val snapshot = try {
                parseYahoo(get(yahooUrl(candidate)))
            } catch (e: FileNotFoundException) {
                null
            }
            snapshot?.let {
                publish(candidate, it)
                Stock(candidate, it.name ?: candidate, Source.YAHOO)
            }
        }
    }

    private fun publish(symbol: String, snapshot: Snapshot?) {
        if (snapshot == null) throw IOException("沒有資料")
        _quotes.update { it + (symbol to snapshot.quote) }
        _history.update { it + (symbol to snapshot.closes) }
    }

    private fun parse(stock: Stock, text: String) =
        if (stock.source == Source.TAIFEX) parseTaifex(text) else parseYahoo(text)

    private fun download(stock: Stock): String {
        if (stock.source == Source.YAHOO) return get(yahooUrl(stock.symbol))
        val format = DateTimeFormatter.ofPattern("yyyy/MM/dd")
        val today = LocalDate.now(TAIPEI)
        // 期交所一次最多查一個月
        val form = mapOf(
            "down_type" to "1",
            "commodity_id" to stock.symbol,
            "queryStartDate" to today.minusMonths(1).plusDays(1).format(format),
            "queryEndDate" to today.format(format),
        )
        return get(
            "https://www.taifex.com.tw/cht/3/futDataDown",
            form.entries.joinToString("&") { (key, value) -> "$key=${URLEncoder.encode(value, "UTF-8")}" },
            Charset.forName("Big5"),
        )
    }

    private fun yahooUrl(symbol: String) =
        "https://query1.finance.yahoo.com/v8/finance/chart/${URLEncoder.encode(symbol, "UTF-8")}?range=1mo&interval=1d"

    private suspend fun waitFor(millis: Long) {
        withTimeoutOrNull(millis) { refreshes.first() }
    }

    /** 證交所限制查詢頻率，所以一檔一檔慢慢補，補過的幾小時內不再查。 */
    private suspend fun fillHistory(selected: () -> Stock) {
        while (true) {
            val next = (listOf(selected()) + WATCHLIST).firstOrNull { it.source == Source.TWSE && isStale(it) }
            if (next == null) {
                delay(60_000)
                continue
            }
            val done = attempt {
                val today = LocalDate.now(TAIPEI)
                var closes = fetchMonth(next, today)
                if (closes.size < MONTH) {
                    delay(REQUEST_GAP)
                    closes = fetchMonth(next, today.minusMonths(1)) + closes
                }
                if (closes.isEmpty()) throw IOException("沒有資料")
                closes = closes.takeLast(MONTH)
                historyFile(next).writeText(closes.joinToString("\n") { "${it.date} ${it.price}" })
                _history.update { it + (next.symbol to closes) }
            }
            delay(if (done) REQUEST_GAP else 30_000)
        }
    }

    private fun isStale(stock: Stock) = System.currentTimeMillis() - historyFile(stock).lastModified() > HISTORY_AGE

    private fun fetchMonth(stock: Stock, day: LocalDate): List<Close> {
        val month = day.withDayOfMonth(1).format(DateTimeFormatter.BASIC_ISO_DATE)
        val base = "https://www.twse.com.tw"
        return if (stock.isIndex) {
            parseMonth(get("$base/indicesReport/MI_5MINS_HIST?response=json&date=$month"), column = 4)
        } else {
            parseMonth(get("$base/exchangeReport/STOCK_DAY?response=json&date=$month&stockNo=${stock.symbol}"), column = 6)
        }
    }

    /** 抓不到就保留舊資料，稍後再試。 */
    private suspend fun attempt(block: suspend () -> Unit): Boolean = try {
        block()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    private fun get(url: String, form: String? = null, charset: Charset = Charsets.UTF_8): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        // Yahoo 會擋掉 Java 預設的名稱
        if ("yahoo.com" in url) connection.setRequestProperty("User-Agent", "Mozilla/5.0")
        try {
            if (form != null) {
                connection.doOutput = true
                connection.outputStream.use { it.write(form.toByteArray()) }
            }
            if (connection.responseCode == HttpURLConnection.HTTP_NOT_FOUND) throw FileNotFoundException(url)
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
            return connection.inputStream.bufferedReader(charset).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private val quotesFile get() = File(dir, "quotes.json")
    private fun snapshotFile(stock: Stock) = File(dir, "world_${stock.symbol.filter(Char::isLetterOrDigit)}.txt")
    private fun historyFile(stock: Stock) = File(dir, "${stock.symbol}.txt")

    companion object {
        val TAIPEI: ZoneId = ZoneId.of("Asia/Taipei")

        /** 一個月大約 22 個交易日。 */
        const val MONTH = 22
        private val WORLD = (INDICES + GLOBAL).filter { it.source != Source.TWSE }
        private const val REQUEST_GAP = 2_500L
        private const val HISTORY_AGE = 6 * 60 * 60 * 1000L

        private fun marketOpen(): Boolean {
            val now = ZonedDateTime.now(TAIPEI)
            return now.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) &&
                now.toLocalTime() in LocalTime.of(9, 0)..LocalTime.of(13, 35)
        }
    }
}
