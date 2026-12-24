package com.even99322.album

import com.even99322.album.stock.ALL_STOCKS
import com.even99322.album.stock.Close
import com.even99322.album.stock.monthPercent
import com.even99322.album.stock.parseTaifex
import com.even99322.album.stock.parseYahoo
import com.even99322.album.stock.searchStocks
import com.even99322.album.stock.statsOf
import com.even99322.album.stock.yahooSymbol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WorldTest {
    @Test
    fun publishedSymbolsStayAvailable() {
        // 1.2.0 的開啟順序可能用到這些代號，少一個就會有人打不開相簿
        val published = listOf("t00", "2330", "2317", "2454", "2308", "2382", "2412", "2881", "2603", "0050")
        assertTrue(ALL_STOCKS.map { it.symbol }.containsAll(published))
        assertEquals(ALL_STOCKS.size, ALL_STOCKS.map { it.symbol }.toSet().size)
    }

    @Test
    fun yahooUsesLastDailyCloseAsPrevious() {
        // 12/21 到 12/23 三根日線，22 日缺值；chartPreviousClose 是一個月前的價格
        val snapshot = parseYahoo(
            """{"chart":{"result":[{"meta":{"regularMarketPrice":110.0,"regularMarketTime":1798059600,"gmtoffset":-18000,
                "regularMarketDayHigh":111.0,"regularMarketDayLow":99.0,"chartPreviousClose":50.0,"shortName":"Test"},
                "timestamp":[1797863400,1797949800,1798036200],
                "indicators":{"quote":[{"open":[1,null,101.0],"close":[100.0,null,109.5]}]}}],"error":null}}""",
        )!!
        assertEquals(LocalDate.of(2026, 12, 23), snapshot.quote.date)
        assertEquals("16:00", snapshot.quote.time)
        assertEquals(100.0, snapshot.quote.previous, 0.0)
        assertEquals(10.0, snapshot.quote.percent, 1e-9)
        assertEquals(101.0, snapshot.quote.open!!, 0.0)
        assertEquals(listOf(100.0, 110.0), snapshot.closes.map { it.price })
        assertEquals("Test", snapshot.name)
    }

    @Test
    fun yahooErrorHasNoSnapshot() {
        assertNull(parseYahoo("""{"chart":{"result":null,"error":{"code":"Not Found"}}}"""))
    }

    @Test
    fun taifexTakesNearestMonthOfDaySession() {
        val snapshot = parseTaifex(
            """
            交易日期,契約,到期月份(週別),開盤價,最高價,最低價,收盤價,漲跌價,漲跌%,成交量,交易時段
            2026/12/23,TX,202701,100,120,90,110,10,10%,5,一般
            2026/12/23,TX,202702,100,120,90,111,10,10%,5,一般
            2026/12/23,TX,202612W4,100,120,90,112,10,10%,5,一般
            2026/12/23,TX,202701/202702,-,-,-,1,-,-,5,一般
            2026/12/23,TX,202701,100,120,90,115,15,10%,5,盤後
            2026/12/22,TX,202701  ,100,120,90,100,-5,5%,5,一般
            """.trimIndent(),
        )!!
        assertEquals(110.0, snapshot.quote.price, 0.0)
        assertEquals(100.0, snapshot.quote.previous, 0.0)
        assertEquals(listOf(100.0, 110.0), snapshot.closes.map { it.price })
        assertNull(parseTaifex("<html>查無資料</html>"))
    }

    @Test
    fun search() {
        assertEquals(listOf("2330"), searchStocks("台積").map { it.symbol })
        assertEquals(listOf("^GSPC"), searchStocks("gspc").map { it.symbol })
        assertEquals("7203.T", yahooSymbol("豐田"))
        assertEquals("AAPL", yahooSymbol(" aapl "))
        assertEquals("2002.TW", yahooSymbol("2002"))
        assertEquals("00878.TW", yahooSymbol("00878"))
        assertEquals("7203.T", yahooSymbol("7203.t"))
        assertNull(yahooSymbol("不存在的公司"))
    }

    @Test
    fun statistics() {
        val closes = (0 until 22).map { Close(LocalDate.of(2026, 12, 1).plusDays(it.toLong()), 100.0 + it) }
        assertEquals(21.0, monthPercent(closes)!!, 1e-9)
        assertTrue(statsOf(closes)!!.bullish)
        assertNull(statsOf(closes.take(5)))
        assertNull(monthPercent(closes.take(1)))
    }
}
