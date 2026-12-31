package org.example.configserver.jwks

import org.springframework.stereotype.Component
import java.security.KeyFactory
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

@Component
class RsaPublicKeyParser(private val rsaKeyFactory: KeyFactory) {

    private val base64Decoder: Base64.Decoder = Base64.getDecoder()

    fun parse(publicKeyPem: String?): RSAPublicKey =
        try {
            val base64 = requireNotNull(publicKeyPem)
                .replace(PEM_BOUNDARY, "")
                .replace(WHITESPACE, "")

            rsaKeyFactory.generatePublic(X509EncodedKeySpec(base64Decoder.decode(base64))) as RSAPublicKey
        } catch (e: Exception) {
            throw IllegalArgumentException("Failed to parse RSA public key", e)
        }

    private companion object {
        private val PEM_BOUNDARY = Regex("""-----\w+ PUBLIC KEY-----""")
        private val WHITESPACE = Regex("""\s""")
    }
}
