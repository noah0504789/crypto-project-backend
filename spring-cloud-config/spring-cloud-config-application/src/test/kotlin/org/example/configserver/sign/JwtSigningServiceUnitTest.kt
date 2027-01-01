package org.example.configserver.sign

import org.assertj.core.api.Assertions.assertThat
import org.example.configserver.sign.dto.SignRequest
import org.example.configserver.vault.dto.VaultTransitSignResult
import org.example.configserver.vault.port.out.VaultTransitSignPort
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.BDDMockito.given
import org.mockito.Mock
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.verify
import org.mockito.junit.jupiter.MockitoExtension

@ExtendWith(MockitoExtension::class)
class JwtSigningServiceUnitTest {

    @Mock
    private lateinit var jwtSigningInputDigester: JwtSigningInputDigester

    @Mock
    private lateinit var vaultTransitSigner: VaultTransitSignPort

    @Mock
    private lateinit var vaultSignatureParser: VaultSignatureParser

    private lateinit var sut: JwtSigningService

    @BeforeEach
    fun setUp() {
        sut = JwtSigningService(jwtSigningInputDigester, vaultTransitSigner, vaultSignatureParser)
    }

    @Test
    @DisplayName("JWT 서명 요청을 처리하고 SignResponse를 반환한다")
    fun sign() {
        // given
        val request = SignRequest(
            keyName = "jwt-key",
            keyVersion = 3,
            headerB64u = "header-b64u",
            payloadB64u = "payload-b64u",
        )

        val digestB64 = "digest-base64"
        val vaultResult = VaultTransitSignResult(signature = "vault:v3:signature-base64", keyVersion = "3")
        val sigB64u = "signature-base64url"

        given(jwtSigningInputDigester.digestToBase64(request.headerB64u, request.payloadB64u)).willReturn(digestB64)

        given(vaultTransitSigner.sign(request.keyName, request.keyVersion, digestB64)).willReturn(vaultResult)

        given(vaultSignatureParser.toBase64Url(vaultResult.signature))
            .willReturn(sigB64u)

        // when
        val response = sut.sign(request)

        // then
        assertThat(response.kid).isEqualTo("jwt-key:3")
        assertThat(response.alg).isEqualTo("RS256")
        assertThat(response.sigB64u).isEqualTo(sigB64u)
    }

    @Test
    @DisplayName("header와 payload를 digest로 변환한 뒤 Vault 서명 요청에 사용한다")
    fun useDigestAsVaultSignInput() {
        // given
        val request = SignRequest(
            keyName = "jwt-key",
            keyVersion = 5,
            headerB64u = "header-b64u",
            payloadB64u = "payload-b64u",
        )

        val digestB64 = "digest-base64"
        val vaultResult = VaultTransitSignResult(signature = "vault:v5:signature-base64", keyVersion = "5")

        given(jwtSigningInputDigester.digestToBase64("header-b64u", "payload-b64u"))
            .willReturn(digestB64)

        given(vaultTransitSigner.sign("jwt-key", 5, digestB64))
            .willReturn(vaultResult)

        given(vaultSignatureParser.toBase64Url("vault:v5:signature-base64"))
            .willReturn("signature-base64url")

        // when
        sut.sign(request)

        // then
        verify(jwtSigningInputDigester).digestToBase64("header-b64u", "payload-b64u")

        verify(vaultTransitSigner).sign("jwt-key", 5, digestB64)
    }

    @Test
    @DisplayName("Vault signature를 Base64Url signature로 변환해 응답에 담는다")
    fun convertVaultSignatureToBase64UrlSignature() {
        // given
        val request = SignRequest(
            keyName = "jwt-key",
            keyVersion = 1,
            headerB64u = "header",
            payloadB64u = "payload",
        )

        val vaultResult = VaultTransitSignResult(signature = "vault:v1:signature-base64", keyVersion = "1")

        given(jwtSigningInputDigester.digestToBase64("header", "payload"))
            .willReturn("digest-base64")

        given(vaultTransitSigner.sign("jwt-key", 1, "digest-base64"))
            .willReturn(vaultResult)

        given(vaultSignatureParser.toBase64Url("vault:v1:signature-base64"))
            .willReturn("signature-base64url")

        // when
        val response = sut.sign(request)

        // then
        verify(vaultSignatureParser).toBase64Url("vault:v1:signature-base64")
        assertThat(response.sigB64u).isEqualTo("signature-base64url")
    }

    @Test
    @DisplayName("kid는 요청 keyName과 Vault 응답 keyVersion을 조합해 생성한다")
    fun createKidFromRequestKeyNameAndVaultKeyVersion() {
        // given
        val request = SignRequest(
            keyName = "jwt-key",
            keyVersion = 2,
            headerB64u = "header",
            payloadB64u = "payload",
        )

        val vaultResult = VaultTransitSignResult(signature = "vault:v9:signature-base64", keyVersion = "9")

        given(jwtSigningInputDigester.digestToBase64("header", "payload"))
            .willReturn("digest-base64")

        given(vaultTransitSigner.sign("jwt-key", 2, "digest-base64"))
            .willReturn(vaultResult)

        given(vaultSignatureParser.toBase64Url("vault:v9:signature-base64"))
            .willReturn("signature-base64url")

        // when
        val response = sut.sign(request)

        // then
        assertThat(response.kid).isEqualTo("jwt-key:9")
    }

    @Test
    @DisplayName("digest 생성, Vault 서명, signature 변환 순서로 처리한다")
    fun processInOrder() {
        // given
        val request = SignRequest(
            keyName = "jwt-key",
            keyVersion = 3,
            headerB64u = "header",
            payloadB64u = "payload",
        )

        val vaultResult = VaultTransitSignResult(signature = "vault:v3:signature-base64", keyVersion = "3")

        given(jwtSigningInputDigester.digestToBase64("header", "payload"))
            .willReturn("digest-base64")

        given(vaultTransitSigner.sign("jwt-key", 3, "digest-base64"))
            .willReturn(vaultResult)

        given(vaultSignatureParser.toBase64Url("vault:v3:signature-base64"))
            .willReturn("signature-base64url")

        // when
        sut.sign(request)

        // then
        val order = inOrder(jwtSigningInputDigester, vaultTransitSigner, vaultSignatureParser)

        order.verify(jwtSigningInputDigester)
            .digestToBase64("header", "payload")

        order.verify(vaultTransitSigner)
            .sign("jwt-key", 3, "digest-base64")

        order.verify(vaultSignatureParser)
            .toBase64Url("vault:v3:signature-base64")
    }
}
