package org.example.configserver.jwks

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("RsaPublicKeyParser 단위 테스트")
class RsaPublicKeyParserUnitTest {

    private val parser = RsaPublicKeyParser(createRsaKeyFactory())

    @Test
    @DisplayName("PEM 형식의 public key를 RSAPublicKey로 변환한다")
    fun parsePemPublicKeyToRsaPublicKey() {
        // given
        val keyPair = createRsaKeyPair()
        val originalPublicKey = keyPair.public as RSAPublicKey

        val publicKeyPem = toPem(originalPublicKey)

        // when
        val result = parser.parse(publicKeyPem)

        // then
        assertThat(result.modulus).isEqualTo(originalPublicKey.modulus)
        assertThat(result.publicExponent).isEqualTo(originalPublicKey.publicExponent)
    }

    @Test
    @DisplayName("PEM에 개행과 공백이 있어도 RSAPublicKey로 변환한다")
    fun parsePemPublicKeyWithWhitespaces() {
        // given
        val keyPair = createRsaKeyPair()
        val originalPublicKey = keyPair.public as RSAPublicKey

        val publicKeyPem = toPem(originalPublicKey)
            .replace("-----BEGIN PUBLIC KEY-----", "-----BEGIN PUBLIC KEY-----\n\n")
            .replace("-----END PUBLIC KEY-----", "\n\n-----END PUBLIC KEY-----")

        // when
        val result = parser.parse(publicKeyPem)

        // then
        assertThat(result.modulus).isEqualTo(originalPublicKey.modulus)
        assertThat(result.publicExponent).isEqualTo(originalPublicKey.publicExponent)
    }

    @Test
    @DisplayName("잘못된 PEM 문자열이면 예외가 발생한다")
    fun throwExceptionWhenPemIsInvalid() {
        assertThatThrownBy { parser.parse("invalid-pem") }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("Failed to parse RSA public key")
    }

    @Test
    @DisplayName("PEM 값이 null이면 예외가 발생한다")
    fun throwExceptionWhenPemIsNull() {
        assertThatThrownBy { parser.parse(null) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("Failed to parse RSA public key")
    }

    @Test
    @DisplayName("Base64는 맞지만 RSA public key 형식이 아니면 예외가 발생한다")
    fun throwExceptionWhenDecodedBytesAreNotRsaPublicKey() {
        // given
        val invalidBase64 = Base64.getEncoder().encodeToString("not-rsa-key".toByteArray())

        val publicKeyPem = """
            -----BEGIN PUBLIC KEY-----
            $invalidBase64
            -----END PUBLIC KEY-----
        """.trimIndent() + "\n"

        // when & then
        assertThatThrownBy { parser.parse(publicKeyPem) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("Failed to parse RSA public key")
    }

    private fun createRsaKeyFactory(): KeyFactory {
        try {
            return KeyFactory.getInstance("RSA")
        } catch (e: Exception) {
            throw IllegalStateException(e)
        }
    }

    private fun createRsaKeyPair(): KeyPair {
        val generator = KeyPairGenerator.getInstance("RSA")
        generator.initialize(2048)
        return generator.generateKeyPair()
    }

    private fun toPem(publicKey: RSAPublicKey): String {
        val base64 = Base64.getMimeEncoder(64, "\n".toByteArray())
            .encodeToString(publicKey.encoded)

        return """
            -----BEGIN PUBLIC KEY-----
            $base64
            -----END PUBLIC KEY-----
        """.trimIndent() + "\n"
    }
}
