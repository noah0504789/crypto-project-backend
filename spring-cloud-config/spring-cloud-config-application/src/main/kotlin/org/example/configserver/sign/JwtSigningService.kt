package org.example.configserver.sign

import org.example.configserver.sign.dto.SignRequest
import org.example.configserver.sign.dto.SignResponse
import org.example.configserver.vault.kidOf
import org.example.configserver.vault.port.out.VaultTransitSignPort
import org.springframework.stereotype.Service

@Service
class JwtSigningService(
    private val jwtSigningInputDigester: JwtSigningInputDigester,
    private val vaultTransitSignPort: VaultTransitSignPort,
    private val vaultSignatureParser: VaultSignatureParser,
) {

    fun sign(request: SignRequest): SignResponse {
        val digestB64 = jwtSigningInputDigester.digestToBase64(request.headerB64u, request.payloadB64u)
        val result = vaultTransitSignPort.sign(request.keyName, request.keyVersion, digestB64)

        return SignResponse(
            kid = kidOf(request.keyName, result.keyVersion),
            alg = "RS256",
            sigB64u = vaultSignatureParser.toBase64Url(result.signature),
        )
    }
}
