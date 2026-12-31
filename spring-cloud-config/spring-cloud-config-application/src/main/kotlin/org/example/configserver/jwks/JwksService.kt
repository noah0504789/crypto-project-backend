package org.example.configserver.jwks

import org.example.configserver.vault.port.out.VaultTransitKeyReaderPort
import org.springframework.stereotype.Service

@Service
class JwksService(
    private val vaultTransitKeyReaderPort: VaultTransitKeyReaderPort,
    private val rsaPublicKeyParser: RsaPublicKeyParser,
    private val jwkSetFactory: JwkSetFactory,
) {

    fun getJwks(keyName: String): Map<String, Any> {
        val transitKey = vaultTransitKeyReaderPort.readLatestKey(keyName)
        val publicKey = rsaPublicKeyParser.parse(transitKey.publicKeyPem)

        return jwkSetFactory.create(publicKey, transitKey.kid())
    }
}
