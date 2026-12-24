package com.even99322.album

import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import com.even99322.album.data.Space
import com.even99322.album.data.toHex
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.util.UUID

/**
 * 平常只看得到股市畫面。依序點對股票才會打開對應的空間；離開 App 就關上。
 * 每個空間各有一組順序，長度固定，所以一組不可能是另一組的開頭。
 */
class AppLock(context: Context) {

    sealed interface State {
        data object Closed : State

        /** 已用指紋或螢幕鎖確認是本人，接著要設定一般相簿的順序。 */
        data object Verified : State
        data class Open(val space: Space) : State
    }

    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val prefs = context.getSharedPreferences("lock", Context.MODE_PRIVATE)
    private val taps = ArrayDeque<String>()

    private val _state = MutableStateFlow<State>(State.Closed)
    val state: StateFlow<State> = _state.asStateFlow()

    /** 手機有設定螢幕鎖，才能驗證是不是本人。 */
    val canVerify: Boolean get() = keyguard.isDeviceSecure

    /** 順序點對之後，還要不要再驗證指紋。 */
    var askFingerprint: Boolean
        get() = prefs.getBoolean(ASK_FINGERPRINT, true)
        set(value) = prefs.edit().putBoolean(ASK_FINGERPRINT, value).apply()

    fun close() {
        taps.clear()
        _state.value = State.Closed
    }

    fun open(space: Space) {
        _state.value = State.Open(space)
    }

    fun hasCode(space: Space) = prefs.contains(key(space))

    /** 記住最近點的幾檔；剛好湊成某個空間的順序時回傳那個空間。 */
    fun tap(symbol: String): Space? {
        taps.addLast(symbol)
        if (taps.size > CODE_LENGTH) taps.removeFirst()
        return Space.entries.firstOrNull { matches(it, taps) }?.also { taps.clear() }
    }

    /** 全部點同一檔，或和另一個空間相同時不接受。 */
    fun accepts(space: Space, code: List<String>) =
        code.size == CODE_LENGTH && code.distinct().size > 1 && Space.entries.none { it != space && matches(it, code) }

    fun setCode(space: Space, code: List<String>) {
        val salt = UUID.randomUUID().toString()
        prefs.edit().putString(key(space), "$salt:${hash(salt, code)}").commit()
    }

    /** 順序點對之後打開空間；需要時先跳出指紋驗證。 */
    fun requestOpen(activity: Context, space: Space) {
        if (askFingerprint && canVerify) verify(activity) { open(space) } else open(space)
    }

    /** 第一次使用或忘記順序時，確認是本人後才能設定。 */
    fun requestSetup(activity: Context) {
        if (canVerify) {
            verify(activity) { _state.value = State.Verified }
        } else if (!hasCode(Space.MAIN)) {
            _state.value = State.Verified
        }
    }

    /** 取消或失敗時什麼都不做，停在原本的畫面。 */
    private fun verify(activity: Context, onSuccess: () -> Unit) {
        BiometricPrompt.Builder(activity)
            // 系統視窗會蓋在股市畫面上，所以不提到相簿
            .setTitle("驗證身分")
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build()
            .authenticate(
                CancellationSignal(),
                activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
                },
            )
    }

    private fun matches(space: Space, code: List<String>): Boolean {
        if (code.size != CODE_LENGTH) return false
        val (salt, hash) = prefs.getString(key(space), null)?.split(":") ?: return false
        return hash(salt, code) == hash
    }

    private fun hash(salt: String, code: List<String>) =
        MessageDigest.getInstance("SHA-256").digest((salt + code.joinToString(",")).toByteArray()).toHex()

    private fun key(space: Space) = "code_${space.ordinal}"

    companion object {
        const val CODE_LENGTH = 5
        private const val ASK_FINGERPRINT = "ask_fingerprint"
    }
}
