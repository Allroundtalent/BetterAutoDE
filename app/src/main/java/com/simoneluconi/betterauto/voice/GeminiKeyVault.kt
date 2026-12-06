package com.simoneluconi.betterauto.voice

import android.util.Base64
import com.simoneluconi.betterauto.BuildConfig
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal object GeminiKeyVault {
    fun loadKey(): String {
        if (
            BuildConfig.GEMINI_ENC_KEY.isBlank() ||
            BuildConfig.GEMINI_ENC_IV.isBlank() ||
            BuildConfig.GEMINI_KEY_SECRET.isBlank()
        ) {
            return ""
        }
        return runCatching {
            val keyBytes = MessageDigest.getInstance("SHA-256")
                .digest(BuildConfig.GEMINI_KEY_SECRET.toByteArray(StandardCharsets.UTF_8))
            val keySpec = SecretKeySpec(keyBytes, "AES")
            val iv = Base64.decode(BuildConfig.GEMINI_ENC_IV, Base64.DEFAULT)
            val cipherText = Base64.decode(BuildConfig.GEMINI_ENC_KEY, Base64.DEFAULT)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(128, iv))
            }
            String(cipher.doFinal(cipherText), StandardCharsets.UTF_8)
        }.getOrDefault("")
    }
}
