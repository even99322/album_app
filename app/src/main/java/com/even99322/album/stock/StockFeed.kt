package com.even99322.album.stock

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** 從臺灣證券交易所抓報價與近一個月走勢；上次的結果留在快取，沒有網路時照樣顯示。 */
class StockFeed(context: Context) {

    private val dir = File(context.cacheDir, "stock")

    private val _quotes = MutableStateFlow<Map<String, Quote>>(emptyMap())
    val quotes: StateFlow<Map<String, Quote>> = _quotes.asStateFlow()

    private val _history = MutableStateFlow<Map<String, List<Close>>>(emptyMap())
    val history: StateFlow<Map<String, List<Close>>> = _history.asStateFlow()

    /** 股市畫面顯示期間持續執行；[selected] 是目前圖表上的股票，優先載入。 */
    suspend fun run(selected: () -> Stock) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        if (_quotes.value.isEmpty()) loadCache()
        coroutineScope {
            launch { pollQuotes() }
            launch { fillHistory(selected) }
        }
    }

    private fun loadCache() {
        runCatching { _quotes.value = parseQuotes(quotesFile.readText()) }
        WATCHLIST.forEach { stock ->
            runCatching {
                val closes = historyFile(stock).readLines().map { line ->
                    val (date, price) = line.split(" ")
                    Close(LocalDate.parse(date), price.toDouble())
                }
                _history.update { it + (stock.symbol to closes) }
            }
        }
    }

    private suspend fun pollQuotes() {
        val channels = WATCHLIST.joinToString("%7C") { "tse_${it.symbol}.tw" }
        while (true) {
            attempt {
                val json = get("https://mis.twse.com.tw/stock/api/getStockInfo.jsp?json=1&delay=0&ex_ch=$channels")
                val latest = parseQuotes(json)
                if (latest.isNotEmpty()) {
                    _quotes.value = latest
                    quotesFile.writeText(json)
                }
            }
            delay(if (marketOpen()) 15_000 else 120_000)
        }
    }

    /** 證交所限制查詢頻率，所以一檔一檔慢慢補，補過的幾小時內不再查。 */
    private suspend fun fillHistory(selected: () -> Stock) {
        while (true) {
            val next = (listOf(selected()) + WATCHLIST).firstOrNull(::isStale)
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

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private val quotesFile get() = File(dir, "quotes.json")
    private fun historyFile(stock: Stock) = File(dir, "${stock.symbol}.txt")

    companion object {
        val TAIPEI: ZoneId = ZoneId.of("Asia/Taipei")

        /** 一個月大約 22 個交易日。 */
        const val MONTH = 22
        private const val REQUEST_GAP = 2_500L
        private const val HISTORY_AGE = 6 * 60 * 60 * 1000L

        private fun marketOpen(): Boolean {
            val now = ZonedDateTime.now(TAIPEI)
            return now.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) &&
                now.toLocalTime() in LocalTime.of(9, 0)..LocalTime.of(13, 35)
        }
    }
}
