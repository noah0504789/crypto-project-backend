package org.example.configserver.sign

import org.springframework.stereotype.Component
import java.util.Base64

@Component
class VaultSignatureParser {

    private val base64Decoder: Base64.Decoder = Base64.getDecoder()
    private val base64UrlEncoder: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()

    fun toBase64Url(vaultSignature: String?): String {
        require(!vaultSignature.isNullOrBlank()) { "Vault signature is empty" }

        val body = vaultSignature.substringAfterLast(':', missingDelimiterValue = "")
        require(body.isNotEmpty()) { "Invalid Vault signature format" }

        val rawSignature = base64Decoder.decode(body)

        return base64UrlEncoder.encodeToString(rawSignature)
    }
}
