package com.even99322.album.update

import org.json.JSONObject

data class Release(val version: String, val apkUrl: String, val size: Long, val sha256: String?) {

    companion object {
        /** 解析 GitHub「latest release」回應；沒有附 APK 時回傳 null。 */
        fun parse(json: String): Release? {
            val root = JSONObject(json)
            val assets = root.getJSONArray("assets")
            val apk = (0 until assets.length()).map(assets::getJSONObject)
                .firstOrNull { it.getString("name").endsWith(".apk") } ?: return null
            return Release(
                version = root.getString("tag_name").removePrefix("v"),
                apkUrl = apk.getString("browser_download_url"),
                size = apk.getLong("size"),
                sha256 = apk.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
            )
        }
    }
}

/** 逐段比較版本號，1.10.0 比 1.9.0 新。 */
fun isNewer(candidate: String, current: String): Boolean {
    val a = candidate.split(".").map { it.toIntOrNull() ?: 0 }
    val b = current.split(".").map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(a.size, b.size)) {
        val diff = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
        if (diff != 0) return diff > 0
    }
    return false
}
