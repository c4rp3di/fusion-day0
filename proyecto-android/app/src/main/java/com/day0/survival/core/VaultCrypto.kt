package com.day0.survival.core

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Cifrado de la bóveda: clave derivada del PIN (PBKDF2-HMAC-SHA256) + AES-256-GCM. */
object VaultCrypto {
    private const val ITER = 150_000
    private const val CHECK = "day0-vault-ok"

    fun newSalt(): String {
        val b = ByteArray(16); SecureRandom().nextBytes(b)
        return Base64.encodeToString(b, Base64.NO_WRAP)
    }

    fun derive(pin: String, saltB64: String): SecretKey {
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val k = f.generateSecret(PBEKeySpec(pin.toCharArray(), salt, ITER, 256)).encoded
        return SecretKeySpec(k, "AES")
    }

    /** Devuelve (iv, cipher) en Base64. */
    fun encrypt(key: SecretKey, plain: String): Pair<String, String> {
        val iv = ByteArray(12); SecureRandom().nextBytes(iv)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val out = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Pair(Base64.encodeToString(iv, Base64.NO_WRAP), Base64.encodeToString(out, Base64.NO_WRAP))
    }

    fun decrypt(key: SecretKey, ivB64: String, cipherB64: String): String? = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP)))
        String(c.doFinal(Base64.decode(cipherB64, Base64.NO_WRAP)), Charsets.UTF_8)
    } catch (_: Exception) { null }

    fun makeCheck(key: SecretKey): String {
        val (iv, c) = encrypt(key, CHECK)
        return "$iv:$c"
    }

    fun verify(key: SecretKey, check: String): Boolean {
        val p = check.split(":")
        return p.size == 2 && decrypt(key, p[0], p[1]) == CHECK
    }
}
