package org.example.configserver.sign

import java.util.Base64
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("VaultSignatureParser 단위 테스트")
class VaultSignatureParserUnitTest {

    private val parser = VaultSignatureParser()

    @Test
    @DisplayName("Vault signature를 JWT signature용 Base64Url 문자열로 변환한다")
    fun convertVaultSignatureToBase64UrlSignature() {
        // given
        val rawSignature = "signature-bytes".toByteArray()
        val base64Signature = Base64.getEncoder().encodeToString(rawSignature)
        val vaultSignature = "vault:v1:$base64Signature"

        // when
        val result = parser.toBase64Url(vaultSignature)

        // then
        val expected = Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(rawSignature)

        assertThat(result).isEqualTo(expected)
    }

    @Test
    @DisplayName("Vault signature가 null이면 예외가 발생한다")
    fun throwExceptionWhenVaultSignatureIsNull() {
        assertThatThrownBy { parser.toBase64Url(null) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("Vault signature")
    }

    @Test
    @DisplayName("Vault signature가 빈 문자열이면 예외가 발생한다")
    fun throwExceptionWhenVaultSignatureIsBlank() {
        assertThatThrownBy { parser.toBase64Url(" ") }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("Vault signature")
    }

    @Test
    @DisplayName("Vault signature 형식이 잘못되면 예외가 발생한다")
    fun throwExceptionWhenVaultSignatureFormatIsInvalid() {
        assertThatThrownBy { parser.toBase64Url("invalid-signature") }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("Invalid Vault signature format")
    }

    @Test
    @DisplayName("Vault signature에서 마지막 콜론 뒤의 값을 signature 본문으로 사용한다")
    fun useValueAfterLastColonAsSignatureBody() {
        // given
        val rawSignature = "abc".toByteArray()
        val base64Signature = Base64.getEncoder().encodeToString(rawSignature)
        val vaultSignature = "vault:v3:$base64Signature"

        // when
        val result = parser.toBase64Url(vaultSignature)

        // then
        val expected = Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(rawSignature)

        assertThat(result).isEqualTo(expected)
    }
}
