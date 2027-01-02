package org.example.configserver.vault.adapter.out

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.example.configserver.vault.adapter.out.properties.VaultTransitProperties
import org.example.configserver.vault.exception.ConfigInfrastructureException
import org.example.configserver.vault.exception.VaultKeyNotFoundException
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.BDDMockito.given
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.springframework.vault.core.VaultTemplate
import org.springframework.vault.support.VaultResponse

@ExtendWith(MockitoExtension::class)
class VaultTransitKeyReaderUnitTest {

    @Mock
    private lateinit var vaultTemplate: VaultTemplate

    private lateinit var reader: VaultTransitKeyReader

    @BeforeEach
    fun setUp() {
        val properties = VaultTransitProperties(signPathPrefix = "transit/sign/", keyPathPrefix = "transit/keys/")
        reader = VaultTransitKeyReader(vaultTemplate, properties)
    }

    @Test
    @DisplayName("Vault Transit key 응답에서 최신 public key 정보를 읽어온다")
    fun readLatestPublicKeyInfo() {
        // given
        val keyName = "jwt-key"
        val publicKeyPem = """
            -----BEGIN PUBLIC KEY-----
            MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAtest
            -----END PUBLIC KEY-----
        """.trimIndent() + "\n"

        val response = vaultResponse(
            "latest_version" to 2,
            "keys" to mapOf(
                "1" to mapOf("public_key" to "old-public-key"),
                "2" to mapOf("public_key" to publicKeyPem)
            )
        )

        given(vaultTemplate.read("transit/keys/$keyName"))
            .willReturn(response)

        // when
        val result = reader.readLatestKey(keyName)

        // then
        assertThat(result.keyName).isEqualTo(keyName)
        assertThat(result.version).isEqualTo("2")
        assertThat(result.publicKeyPem).isEqualTo(publicKeyPem)
    }

    @Test
    @DisplayName("VaultTemplate은 transit/keys/{keyName} 경로로 조회한다")
    fun readFromTransitKeysPath() {
        // given
        val keyName = "oauth-jwt-key"

        val response = vaultResponse(
            "latest_version" to "1",
            "keys" to mapOf(
                "1" to mapOf("public_key" to "public-key-pem")
            )
        )

        given(vaultTemplate.read("transit/keys/$keyName"))
            .willReturn(response)

        // when
        val result = reader.readLatestKey(keyName)

        // then
        assertThat(result.keyName).isEqualTo(keyName)
        assertThat(result.version).isEqualTo("1")
        assertThat(result.publicKeyPem).isEqualTo("public-key-pem")
    }

    @Test
    @DisplayName("Vault 응답이 null이면 예외가 발생한다")
    fun throwExceptionWhenVaultResponseIsNull() {
        // given
        val keyName = "jwt-key"

        given(vaultTemplate.read("transit/keys/$keyName"))
            .willReturn(null)

        // when & then
        assertThatThrownBy { reader.readLatestKey(keyName) }
            .isInstanceOf(VaultKeyNotFoundException::class.java)
            .hasMessageContaining("Vault key response is empty")
            .hasMessageContaining(keyName)
    }

    @Test
    @DisplayName("Vault 응답 data가 null이면 예외가 발생한다")
    fun throwExceptionWhenVaultResponseDataIsNull() {
        // given
        val keyName = "jwt-key"

        val response = VaultResponse()

        given(vaultTemplate.read("transit/keys/$keyName"))
            .willReturn(response)

        // when & then
        assertThatThrownBy { reader.readLatestKey(keyName) }
            .isInstanceOf(VaultKeyNotFoundException::class.java)
            .hasMessageContaining("Vault key response is empty")
            .hasMessageContaining(keyName)
    }

    @Test
    @DisplayName("keys 필드가 Map이 아니면 예외가 발생한다")
    fun throwExceptionWhenKeysFieldIsNotMap() {
        // given
        val keyName = "jwt-key"

        val response = vaultResponse(
            "latest_version" to 2,
            "keys" to "invalid-keys"
        )

        given(vaultTemplate.read("transit/keys/$keyName"))
            .willReturn(response)

        // when & then
        assertThatThrownBy { reader.readLatestKey(keyName) }
            .isInstanceOf(ConfigInfrastructureException::class.java)
            .hasMessageContaining("Vault field is not map")
            .hasMessageContaining("keys")
    }

    @Test
    @DisplayName("최신 버전 metadata가 Map이 아니면 예외가 발생한다")
    fun throwExceptionWhenLatestKeyMetadataIsNotMap() {
        // given
        val keyName = "jwt-key"

        val response = vaultResponse(
            "latest_version" to 2,
            "keys" to mapOf(
                "2" to "invalid-meta"
            )
        )

        given(vaultTemplate.read("transit/keys/$keyName"))
            .willReturn(response)

        // when & then
        assertThatThrownBy { reader.readLatestKey(keyName) }
            .isInstanceOf(ConfigInfrastructureException::class.java)
            .hasMessageContaining("Vault field is not map")
            .hasMessageContaining("keys.2")
    }

    @Test
    @DisplayName("latest_version이 문자열이어도 정상 처리한다")
    fun readLatestVersionWhenLatestVersionIsString() {
        // given
        val keyName = "jwt-key"

        val response = vaultResponse(
            "latest_version" to "3",
            "keys" to mapOf(
                "3" to mapOf("public_key" to "public-key-v3")
            )
        )

        given(vaultTemplate.read("transit/keys/$keyName"))
            .willReturn(response)

        // when
        val result = reader.readLatestKey(keyName)

        // then
        assertThat(result.keyName).isEqualTo(keyName)
        assertThat(result.version).isEqualTo("3")
        assertThat(result.publicKeyPem).isEqualTo("public-key-v3")
    }

    @Test
    @DisplayName("latest_version에 해당하는 key metadata가 없으면 예외가 발생한다")
    fun throwExceptionWhenLatestVersionMetadataIsMissing() {
        // given
        val keyName = "jwt-key"

        val response = vaultResponse(
            "latest_version" to 9,
            "keys" to mapOf(
                "1" to mapOf("public_key" to "public-key-v1")
            )
        )

        given(vaultTemplate.read("transit/keys/$keyName"))
            .willReturn(response)

        // when & then
        assertThatThrownBy { reader.readLatestKey(keyName) }
            .isInstanceOf(ConfigInfrastructureException::class.java)
            .hasMessageContaining("Vault field is not map")
            .hasMessageContaining("keys.9")
    }

    @Test
    @DisplayName("public_key 값이 그대로 반환된다")
    fun returnPublicKeyPemAsIs() {
        // given
        val keyName = "jwt-key"
        val publicKeyPem = """
            -----BEGIN PUBLIC KEY-----
            ABCDEF
            GHIJKL
            -----END PUBLIC KEY-----
        """.trimIndent() + "\n"

        val response = vaultResponse(
            "latest_version" to 1,
            "keys" to mapOf(
                "1" to mapOf("public_key" to publicKeyPem)
            )
        )

        given(vaultTemplate.read("transit/keys/$keyName"))
            .willReturn(response)

        // when
        val result = reader.readLatestKey(keyName)

        // then
        assertThat(result.publicKeyPem).isEqualTo(publicKeyPem)
    }

    @Test
    @DisplayName("Vault 응답에서 latest_version 필드가 빠지면 누락된 경로를 알린다")
    fun rejectMissingLatestVersion() {
        // given
        val response = vaultResponse("keys" to mapOf("2" to mapOf("public_key" to "public-key")))
        given(vaultTemplate.read("transit/keys/jwt-key")).willReturn(response)

        // when & then
        assertThatThrownBy { reader.readLatestKey("jwt-key") }
            .isInstanceOf(ConfigInfrastructureException::class.java)
            .hasMessage("Vault field is missing. field=latest_version")
    }

    @Test
    @DisplayName("Vault 응답에서 public_key 필드가 빠지면 누락된 경로를 알린다")
    fun rejectMissingPublicKey() {
        // given
        val response = vaultResponse(
            "latest_version" to 2,
            "keys" to mapOf("2" to emptyMap<String, Any>()),
        )
        given(vaultTemplate.read("transit/keys/jwt-key")).willReturn(response)

        // when & then
        assertThatThrownBy { reader.readLatestKey("jwt-key") }
            .isInstanceOf(ConfigInfrastructureException::class.java)
            .hasMessage("Vault field is missing. field=keys.2.public_key")
    }
}
