/**
 * 设备验证模块
 *
 * 查看敏感信息前进行本机生物验证。
 * 优先指纹，回落锁屏密码，被供应商页调用。
 *
 * 作者：      @Wujee
 * 创建日期：  2026-11-18
 * 版本：      1.9.0
 *
 * 许可证：内部使用，未经许可不得传播。
 */

package com.lingxi.ai.ui

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/** 查看敏感信息前的本机验证：指纹优先，回落到锁屏密码。 */
object DeviceAuth {

    private const val ALLOWED =
        BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun available(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(ALLOWED) == BiometricManager.BIOMETRIC_SUCCESS

    fun request(activity: FragmentActivity, onSuccess: () -> Unit, onError: () -> Unit) {
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError()
                }
            }
        )

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("验证身份")
            .setSubtitle("查看 API 密钥")
            .setAllowedAuthenticators(ALLOWED)
            .build()

        prompt.authenticate(info)
    }
}
