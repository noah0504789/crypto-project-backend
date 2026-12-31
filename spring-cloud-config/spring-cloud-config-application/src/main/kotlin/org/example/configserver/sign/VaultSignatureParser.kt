package org.example.configserver.sign

import org.springframework.stereotype.Component
import java.util.Base64

@Component
class VaultSignatureParser {

    private val base64Decoder: Base64.Decoder = Base64.getDecoder()
    private val base64UrlEncoder: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()

    fun toBase64Url(vaultSignature: String?): String {
        require(!vaultSignature.isNullOrBlank()) { "Vault signature is empty" }

        val index = vaultSignature.lastIndexOf(':')
        require(index >= 0 && index != vaultSignature.lastIndex) { "Invalid Vault signature format" }

        val rawSignature = base64Decoder.decode(vaultSignature.substring(index + 1))

        return base64UrlEncoder.encodeToString(rawSignature)
    }
}
