package org.example.oauth2.authorizationserver.token.adapter.out.vault

import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.example.common.properties.JwtProperties
import org.example.oauth2.authorizationserver.token.adapter.out.vault.dto.SignRequest
import org.example.oauth2.authorizationserver.token.adapter.out.vault.dto.SignResponse
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm
import org.springframework.security.oauth2.jwt.JwsHeader
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import org.springframework.security.oauth2.jwt.JwtEncodingException
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withServerError
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestTemplate
import java.time.Instant
import java.util.Base64

class Rs256JwtEncoderEdgeUnitTest {

    private val restTemplate = RestTemplate()
    private val server = MockRestServiceServer.createServer(restTemplate)

    @Test
    @DisplayName("서명 요청과 응답을 정해진 JSON 이름으로 주고받는다")
    fun signOverHttp() {
        server.expect(requestTo(SIGN_URI))
            .andExpect(method(HttpMethod.POST))
            .andExpect(jsonPath("$.length()").value(4))
            .andExpect(jsonPath("$.keyName").value("key"))
            .andExpect(jsonPath("$.keyVersion").value(2))
            .andExpect(jsonPath("$.headerB64u").isNotEmpty())
            .andExpect(jsonPath("$.payloadB64u").isNotEmpty())
            .andRespond(
                withSuccess("""{"kid":"key:2","alg":"RS256","sigB64u":"sig"}""", MediaType.APPLICATION_JSON),
            )

        val jwt = encode("key", 2, mapOf("sub" to "user", "iat" to "1778736600", "exp" to 1778740200L))

        server.verify()
        assertThat(jwt.tokenValue).endsWith(".sig").doesNotContain("=")
        assertThat(jwt.issuedAt).isEqualTo(Instant.ofEpochSecond(1778736600))
        assertThat(jwt.expiresAt).isEqualTo(Instant.ofEpochSecond(1778740200))
        assertThat(ObjectMapper().readTree(Base64.getUrlDecoder().decode(jwt.tokenValue.split(".")[1])))
            .isEqualTo(ObjectMapper().readTree("""{"sub":"user","iat":1778736600,"exp":1778740200}"""))
    }

    @Test
    @DisplayName("서명 DTO의 JSON 모양을 유지한다")
    fun dtoFormat() {
        val mapper = ObjectMapper()

        assertThat(mapper.writeValueAsString(SignRequest("key", 1, "h", "p")))
            .isEqualTo("""{"keyName":"key","keyVersion":1,"headerB64u":"h","payloadB64u":"p"}""")
        assertThat(mapper.readValue("""{"sigB64u":"s"}""", SignResponse::class.java))
            .isEqualTo(SignResponse(null, null, "s"))
    }

    @Test
    @DisplayName("키 이름이나 버전이 없으면 이유를 담은 예외를 던진다")
    fun missingKey() {
        val claims = mapOf<String, Any>("sub" to "user")

        assertThatThrownBy { encode(" ", 1, claims) }
            .isInstanceOf(JwtEncodingException::class.java).hasMessage("JWT keyName is empty")
        assertThatThrownBy { encode(null, 1, claims) }
            .isInstanceOf(JwtEncodingException::class.java).hasMessage("JWT keyName is empty")
        assertThatThrownBy { encode("key", null, claims) }
            .isInstanceOf(JwtEncodingException::class.java).hasMessage("JWT keyVersion is null")
    }

    @Test
    @DisplayName("시각 클레임의 타입이 다르면 예외를 던진다")
    fun unsupportedInstant() {
        assertThatThrownBy { encode("key", 1, mapOf("iat" to true)) }
            .isInstanceOf(JwtEncodingException::class.java)
            .hasMessage("Unsupported instant claim type: java.lang.Boolean")
    }

    @Test
    @DisplayName("서명 서버가 실패하면 JwtEncodingException으로 감싼다")
    fun signServerError() {
        server.expect(requestTo(SIGN_URI)).andRespond(withServerError())

        assertThatThrownBy { encode("key", 1, mapOf("sub" to "user")) }
            .isInstanceOf(JwtEncodingException::class.java)
            .hasMessage("Failed to encode JWT")
            .hasCauseInstanceOf(Exception::class.java)
    }

    private fun encode(keyName: String?, keyVersion: Int?, claims: Map<String, Any>): Jwt {
        val properties = JwtProperties(keyName, keyVersion, "iss", "jwks", SIGN_URI, 1L, 1L, 1, 1)
        val claimsSet = JwtClaimsSet.builder().claims { it.putAll(claims) }.build()

        return Rs256JwtEncoder(properties, ObjectMapper(), restTemplate)
            .encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claimsSet))
    }

    private companion object {
        const val SIGN_URI = "http://localhost:9000/sign"
    }
}
