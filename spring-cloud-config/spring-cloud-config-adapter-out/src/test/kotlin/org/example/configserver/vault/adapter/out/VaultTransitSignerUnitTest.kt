package org.example.configserver.vault.adapter.out

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.example.configserver.vault.adapter.out.dto.VaultSignRequest
import org.example.configserver.vault.adapter.out.properties.VaultTransitProperties
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.BDDMockito.given
import org.mockito.Mock
import org.mockito.Mockito.verify
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.springframework.vault.core.VaultTemplate
import org.springframework.vault.support.VaultResponse

@ExtendWith(MockitoExtension::class)
class VaultTransitSignerUnitTest {

    @Mock
    private lateinit var vaultTemplate: VaultTemplate

    private lateinit var sut: VaultTransitSigner

    @BeforeEach
    fun setUp() {
        val properties = VaultTransitProperties(signPathPrefix = "transit/sign/", keyPathPrefix = "transit/keys/")
        sut = VaultTransitSigner(vaultTemplate, properties)
    }

    @Test
    @DisplayName("Vault Transit sign API를 호출하고 signature와 key version을 반환한다")
    fun signWithVaultTransit() {
        // given
        val keyName = "jwt-key"
        val keyVersion = 3
        val digestB64 = "digest-base64"
        val vaultSignature = "vault:v3:signature-base64"

        val response = vaultResponse(
            "signature" to vaultSignature,
            "key_version" to 3
        )

        given(vaultTemplate.write(eq("transit/sign/$keyName"), any<VaultSignRequest>())).willReturn(response)

        // when
        val result = sut.sign(keyName, keyVersion, digestB64)

        // then
        assertThat(result.signature).isEqualTo(vaultSignature)
        assertThat(result.keyVersion).isEqualTo("3")
    }

    @Test
    @DisplayName("VaultTemplate.write는 transit/sign/{keyName} 경로로 호출된다")
    fun callVaultTransitSignPath() {
        // given
        val keyName = "oauth-jwt-key"
        val keyVersion = 1
        val digestB64 = "digest-base64"

        val response = vaultResponse(
            "signature" to "vault:v1:signature-base64",
            "key_version" to 1
        )

        given(vaultTemplate.write(eq("transit/sign/$keyName"), any<VaultSignRequest>())).willReturn(response)

        // when
        sut.sign(keyName, keyVersion, digestB64)

        // then
        verify(vaultTemplate).write(eq("transit/sign/$keyName"), any<VaultSignRequest>())
    }

    @Test
    @DisplayName("Vault sign 요청에는 digest, prehashed, hash_algorithm, signature_algorithm, key_version이 포함된다")
    fun createVaultSignRequestCorrectly() {
        // given
        val keyName = "jwt-key"
        val keyVersion = 5
        val digestB64 = "digest-base64"

        val response = vaultResponse(
            "signature" to "vault:v5:signature-base64",
            "key_version" to 5
        )

        given(vaultTemplate.write(eq("transit/sign/$keyName"), any<VaultSignRequest>())).willReturn(response)

        val captor = argumentCaptor<VaultSignRequest>()

        // when
        sut.sign(keyName, keyVersion, digestB64)

        // then
        verify(vaultTemplate).write(eq("transit/sign/$keyName"), captor.capture())

        val request = captor.firstValue

        assertThat(request.input).isEqualTo(digestB64)
        assertThat(request.prehashed).isTrue()
        assertThat(request.hash_algorithm).isEqualTo("sha2-256")
        assertThat(request.signature_algorithm).isEqualTo("pkcs1v15")
        assertThat(request.key_version).isEqualTo(keyVersion)
    }

    @Test
    @DisplayName("Vault 응답이 null이면 예외가 발생한다")
    fun throwExceptionWhenVaultResponseIsNull() {
        // given
        val keyName = "jwt-key"

        given(vaultTemplate.write(eq("transit/sign/$keyName"), any<VaultSignRequest>())).willReturn(null)

        // when & then
        assertThatThrownBy { sut.sign(keyName, 1, "digest-base64") }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("Vault sign response is empty")
            .hasMessageContaining(keyName)
    }

    @Test
    @DisplayName("Vault 응답 data가 null이면 예외가 발생한다")
    fun throwExceptionWhenVaultResponseDataIsNull() {
        // given
        val keyName = "jwt-key"

        val response = VaultResponse()

        given(vaultTemplate.write(eq("transit/sign/$keyName"), any<VaultSignRequest>())).willReturn(response)

        // when & then
        assertThatThrownBy { sut.sign(keyName, 1, "digest-base64") }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("Vault sign response is empty")
            .hasMessageContaining(keyName)
    }

    @Test
    @DisplayName("Vault 응답의 key_version이 문자열이어도 문자열로 반환한다")
    fun returnKeyVersionAsStringWhenVaultReturnsString() {
        // given
        val keyName = "jwt-key"

        val response = vaultResponse(
            "signature" to "vault:v7:signature-base64",
            "key_version" to "7"
        )

        given(vaultTemplate.write(eq("transit/sign/$keyName"), any<VaultSignRequest>())).willReturn(response)

        // when
        val result = sut.sign(keyName, 7, "digest-base64")

        // then
        assertThat(result.keyVersion).isEqualTo("7")
        assertThat(result.signature).isEqualTo("vault:v7:signature-base64")
    }

    @Test
    @DisplayName("Vault 응답에서 key_version 필드가 빠지면 누락된 경로를 알린다")
    fun rejectMissingKeyVersion() {
        // given
        val response = vaultResponse("signature" to "vault:v1:signature-base64")
        given(vaultTemplate.write(eq("transit/sign/jwt-key"), any<VaultSignRequest>())).willReturn(response)

        // when & then
        assertThatThrownBy { sut.sign("jwt-key", 1, "digest-base64") }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Vault sign response is missing field=key_version")
    }

    @Test
    @DisplayName("Vault 응답에서 signature 필드가 빠지면 누락된 경로를 알린다")
    fun rejectMissingSignature() {
        // given
        val response = vaultResponse("key_version" to 1)
        given(vaultTemplate.write(eq("transit/sign/jwt-key"), any<VaultSignRequest>())).willReturn(response)

        // when & then
        assertThatThrownBy { sut.sign("jwt-key", 1, "digest-base64") }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Vault sign response is missing field=signature")
    }
}
