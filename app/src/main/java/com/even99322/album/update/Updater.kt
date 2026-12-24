package com.even99322.album.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionParams
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.SystemClock
import com.even99322.album.BuildConfig
import com.even99322.album.data.toHex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** 從 GitHub Releases 取得最新 APK 並安裝。 */
class Updater(private val context: Context, private val scope: CoroutineScope) {

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data class UpToDate(val announce: Boolean) : State
        data class Available(val release: Release) : State
        data class Downloading(val release: Release, val progress: Float) : State
        data class Ready(val release: Release, val apk: File) : State
        data class Installing(val release: Release, val apk: File) : State
        data class Failed(val message: String, val retry: State) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private val dir = File(context.cacheDir, "updates")
    private var lastCheck: Long? = null

    /** 每次打開 App 時呼叫；一小時內不重複查詢，失敗也不打擾使用者。 */
    fun checkOnOpen() {
        val due = lastCheck?.let { SystemClock.elapsedRealtime() - it > CHECK_INTERVAL } ?: true
        if (due && (_state.value is State.Idle || _state.value is State.UpToDate)) check(silent = true)
    }

    fun check(silent: Boolean = false) {
        if (_state.value is State.Checking || _state.value is State.Downloading) return
        _state.value = State.Checking
        lastCheck = SystemClock.elapsedRealtime()
        scope.launch {
            try {
                val release = withContext(Dispatchers.IO) { fetchLatest() }
                if (release == null || !isNewer(release.version, BuildConfig.VERSION_NAME)) {
                    withContext(Dispatchers.IO) { dir.deleteRecursively() }
                    _state.value = State.UpToDate(announce = !silent)
                    return@launch
                }
                _state.value = State.Available(release)
                // Wi-Fi 直接抓；行動數據則等使用者按「下載」
                if (!context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered) download(release)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = if (silent) State.Idle else State.Failed("檢查更新失敗，請確認網路連線", State.Idle)
            }
        }
    }

    fun download(release: Release) {
        if (_state.value is State.Downloading) return
        _state.value = State.Downloading(release, 0f)
        scope.launch {
            _state.value = try {
                State.Ready(release, withContext(Dispatchers.IO) { fetchApk(release) })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                State.Failed("下載失敗：${e.message}", State.Available(release))
            }
        }
    }

    fun canInstall() = context.packageManager.canRequestPackageInstalls()

    fun install(ready: State.Ready) {
        _state.value = State.Installing(ready.release, ready.apk)
        scope.launch {
            try {
                withContext(Dispatchers.IO) { commit(ready.apk) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = State.Failed("安裝失敗：${e.message}", ready)
            }
        }
    }

    /** 由 [InstallReceiver] 回報；安裝成功時 App 會被系統重啟，不會走到這裡。 */
    fun onInstallFailed(status: Int, detail: String?) {
        val installing = _state.value as? State.Installing ?: return
        val ready = State.Ready(installing.release, installing.apk)
        _state.value = when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> ready
            PackageInstaller.STATUS_FAILURE_BLOCKED ->
                State.Failed("安裝被系統擋下。請到「設定 › 安全性與隱私權 › 自動封鎖程式」暫時關閉後再試", ready)
            else -> State.Failed("安裝失敗：${detail ?: status}", ready)
        }
    }

    /** 關閉錯誤或「已是最新版本」提示。 */
    fun dismiss() {
        _state.value = (_state.value as? State.Failed)?.retry ?: State.Idle
    }

    private fun fetchLatest(): Release? = connect(BuildConfig.UPDATE_API) { connection ->
        if (connection.responseCode == HttpURLConnection.HTTP_NOT_FOUND) return@connect null
        requireOk(connection)
        Release.parse(connection.inputStream.bufferedReader().readText())
    }

    private fun fetchApk(release: Release): File {
        val apk = File(dir, "${release.version}.apk")
        if (apk.length() == release.size && sha256(apk) == release.sha256) return apk
        dir.deleteRecursively()
        dir.mkdirs()

        val part = File(dir, "download.part")
        connect(release.apkUrl) { connection ->
            requireOk(connection)
            connection.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(1 shl 16)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        total += read
                        _state.value = State.Downloading(release, (total.toFloat() / release.size).coerceIn(0f, 1f))
                    }
                }
            }
        }
        if (part.length() != release.size) throw IOException("檔案不完整")
        if (release.sha256 != null && sha256(part) != release.sha256) throw IOException("檔案校驗不符")
        if (!part.renameTo(apk)) throw IOException("無法儲存檔案")
        return apk
    }

    /** 簽章與套件名稱由系統把關：不是同一把金鑰簽的 APK 一律裝不進來。 */
    private fun commit(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = SessionParams(SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            setInstallReason(PackageManager.INSTALL_REASON_USER)
            setRequireUserAction(SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("album.apk", 0, apk.length()).use { output ->
                apk.inputStream().use { it.copyTo(output) }
                session.fsync(output)
            }
            val callback = PendingIntent.getBroadcast(
                context, id, Intent(context, InstallReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(callback.intentSender)
        }
    }

    private fun <T> connect(url: String, block: (HttpURLConnection) -> T): T {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("User-Agent", "album-app")
        return try {
            block(connection)
        } finally {
            connection.disconnect()
        }
    }

    private fun requireOk(connection: HttpURLConnection) {
        if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    private companion object {
        const val CHECK_INTERVAL = 60 * 60 * 1000L
    }
}
