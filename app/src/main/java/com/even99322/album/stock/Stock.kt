package com.even99322.album.stock

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** 證交所的股票代號；大盤指數是 t00。 */
data class Stock(val symbol: String, val name: String) {
    val isIndex: Boolean get() = symbol == "t00"
}

/** 開啟順序記的是代號，所以這份清單只能增加，不能移除已經發布過的項目。 */
val WATCHLIST = listOf(
    Stock("t00", "加權指數"),
    Stock("2330", "台積電"),
    Stock("2317", "鴻海"),
    Stock("2454", "聯發科"),
    Stock("2308", "台達電"),
    Stock("2382", "廣達"),
    Stock("2412", "中華電"),
    Stock("2881", "富邦金"),
    Stock("2603", "長榮"),
    Stock("0050", "元大台灣50"),
)

data class Quote(
    val date: LocalDate,
    val time: String,
    val price: Double,
    val previous: Double,
    val open: Double?,
    val high: Double?,
    val low: Double?,
    /** 成交張數。 */
    val volume: Long?,
) {
    val change: Double get() = price - previous
    val percent: Double get() = change / previous * 100
}

/** 某一天的收盤價。 */
data class Close(val date: LocalDate, val price: Double)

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

/** 欄位可能是單一價格，也可能是用底線隔開的五檔報價。 */
private fun JSONObject.price(key: String): Double? =
    optString(key).substringBefore('_').toDoubleOrNull()?.takeIf { it > 0 }
