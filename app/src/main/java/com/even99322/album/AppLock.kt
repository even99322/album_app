package com.even99322.album

import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 每次打開或切回 App 都要通過指紋或手機螢幕鎖。 */
class AppLock(context: Context) {

    private val keyguard = context.getSystemService(KeyguardManager::class.java)

    /** 手機本身沒有設定螢幕鎖時無從驗證，只能不上鎖。 */
    val available: Boolean get() = keyguard.isDeviceSecure

    private val _locked = MutableStateFlow(available)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    fun lock() {
        _locked.value = available
    }

    /** 跳出系統驗證視窗；成功後自動解鎖，取消或失敗時呼叫 [onDismissed]。 */
    fun authenticate(activity: Context, onDismissed: () -> Unit) {
        if (!available) {
            _locked.value = false
            return
        }
        BiometricPrompt.Builder(activity)
            .setTitle("解鎖私密相簿")
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build()
            .authenticate(
                CancellationSignal(),
                activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        _locked.value = false
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onDismissed()
                },
            )
    }
}
