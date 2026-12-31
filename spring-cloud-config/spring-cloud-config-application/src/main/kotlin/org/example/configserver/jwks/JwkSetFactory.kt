package org.example.configserver.jwks

import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.KeyUse
import com.nimbusds.jose.jwk.RSAKey
import org.springframework.stereotype.Component
import java.security.interfaces.RSAPublicKey

@Component
class JwkSetFactory {

    fun create(publicKey: RSAPublicKey, kid: String): Map<String, Any> {
        val jwk = RSAKey.Builder(publicKey)
            .keyID(kid)
            .algorithm(JWSAlgorithm.RS256)
            .keyUse(KeyUse.SIGNATURE)
            .build()

        return JWKSet(jwk).toJSONObject()
    }
}
