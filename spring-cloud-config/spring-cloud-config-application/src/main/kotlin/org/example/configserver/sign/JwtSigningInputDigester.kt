package org.example.configserver.sign

import org.springframework.stereotype.Component
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.util.Base64

@Component
class JwtSigningInputDigester {

    private val base64Encoder: Base64.Encoder = Base64.getEncoder()

    fun digestToBase64(headerB64u: String, payloadB64u: String): String =
        try {
            val bytes = "$headerB64u.$payloadB64u".toByteArray(Charsets.US_ASCII)
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)

            base64Encoder.encodeToString(digest)
        } catch (e: NoSuchAlgorithmException) {
            throw IllegalStateException("SHA-256 algorithm is not available", e)
        }
}
