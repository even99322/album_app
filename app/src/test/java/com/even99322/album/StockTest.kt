package com.even99322.album

import com.even99322.album.stock.Close
import com.even99322.album.stock.parseMonth
import com.even99322.album.stock.parseQuotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StockTest {
    @Test
    fun closedMarketQuote() {
        val quote = parseQuotes(
            """{"msgArray":[{"c":"2330","d":"20261224","t":"13:30:00","z":"2120.0000","y":"2065.0000",
                "o":"2100.0000","h":"2140.0000","l":"2095.0000","v":"13512"}]}""",
        ).getValue("2330")
        assertEquals(LocalDate.of(2026, 12, 24), quote.date)
        assertEquals("13:30", quote.time)
        assertEquals(2120.0, quote.price, 0.0)
        assertEquals(55.0, quote.change, 0.0)
        assertEquals(2.663, quote.percent, 0.001)
        assertEquals(13512L, quote.volume)
    }

    @Test
    fun betweenTradesUsesBestBid() {
        val quote = parseQuotes(
            """{"msgArray":[{"c":"2317","d":"20261224","t":"09:00:05","z":"-","y":"219.5000","o":"-","h":"-","l":"-",
                "b":"221.0000_220.5000_","a":"221.5000_222.0000_","v":"-"}]}""",
        ).getValue("2317")
        assertEquals(221.0, quote.price, 0.0)
        assertNull(quote.open)
        assertNull(quote.volume)
    }

    @Test
    fun quoteWithoutDataIsSkipped() {
        assertTrue(parseQuotes("""{"msgArray":[{"c":"2330","y":"-"}]}""").isEmpty())
        assertTrue(parseQuotes("""{"rtmessage":"error"}""").isEmpty())
    }

    @Test
    fun monthlyCloses() {
        val json = """{"stat":"OK","data":[
            ["115/12/01","1","1","2,270.00","2,335.00","2,270.00","2,280.00"," 0.00","1",""],
            ["115/12/02","0","0","--","--","--","--"," 0.00","0",""]]}"""
        assertEquals(listOf(Close(LocalDate.of(2026, 12, 1), 2280.0)), parseMonth(json, column = 6))
        assertTrue(parseMonth("""{"stat":"很抱歉，沒有符合條件的資料!"}""", column = 6).isEmpty())
    }
}
