package com.cloudmusic.md3.core.ncm.crypto

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * Independent Kotlin implementation of NetEase Cloud Music EAPI request encryption.
 * Uses AES-128-ECB with PKCS5Padding over the signed payload digest.
 */
object NcmCrypto {
    private const val EAPI_SECRET = "e82ckenh8dichen8"
    private const val DELIMITER = "-36cd479b6b5-"

    fun encryptEapi(apiPath: String, payloadJson: String): String {
        val digestSource = "nobody${apiPath}use${payloadJson}md5forencrypt"
        val md5Hex = md5LowerHex(digestSource)
        val plain = "$apiPath$DELIMITER$payloadJson$DELIMITER$md5Hex"
        val cipherBytes = aes128EcbEncrypt(plain.toByteArray(StandardCharsets.UTF_8), EAPI_SECRET)
        return bytesToUpperHex(cipherBytes)
    }

    fun md5LowerHex(input: String): String {
        val md = MessageDigest.getInstance("MD5")
        val hash = md.digest(input.toByteArray(StandardCharsets.UTF_8))
        val sb = StringBuilder(hash.size * 2)
        for (b in hash) {
            sb.append(HEX_LOWER[(b.toInt() ushr 4) and 0x0F])
            sb.append(HEX_LOWER[b.toInt() and 0x0F])
        }
        return sb.toString()
    }

    private fun aes128EcbEncrypt(data: ByteArray, key: String): ByteArray {
        val keySpec = SecretKeySpec(key.toByteArray(StandardCharsets.UTF_8), "AES")
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec)
        return cipher.doFinal(data)
    }

    private fun bytesToUpperHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            sb.append(HEX_UPPER[(b.toInt() ushr 4) and 0x0F])
            sb.append(HEX_UPPER[b.toInt() and 0x0F])
        }
        return sb.toString()
    }

    private val HEX_LOWER = "0123456789abcdef".toCharArray()
    private val HEX_UPPER = "0123456789ABCDEF".toCharArray()
}
