package org.example.configserver.jwks.adapter.`in`

import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.example.configserver.jwks.JwksService
import org.example.configserver.sign.JwtSigningService
import org.example.configserver.sign.dto.SignRequest
import org.example.configserver.sign.dto.SignResponse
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
import org.springframework.http.MediaType.APPLICATION_JSON
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders

@ExtendWith(MockitoExtension::class)
class JwksControllerE2ETest {

    private lateinit var mockMvc: MockMvc

    private val objectMapper = ObjectMapper()

    @Mock
    private lateinit var jwksService: JwksService

    @Mock
    private lateinit var jwtSigningService: JwtSigningService

    @BeforeEach
    fun setUp() {
        val controller = JwksController(jwksService, jwtSigningService)

        mockMvc = MockMvcBuilders
            .standaloneSetup(controller)
            .addPlaceholderValue("api-path.jwks", "/.well-known/jwks.json")
            .addPlaceholderValue("api-path.sign", "/sign")
            .build()
    }

    @Test
    @DisplayName("GET /.well-known/jwks.json 요청 시 JWKS를 반환한다")
    fun getJwks() {
        // given
        val keyName = "jwt-key"

        val jwks = mapOf(
            "keys" to listOf(
                mapOf(
                    "kid" to "jwt-key:1",
                    "alg" to "RS256",
                    "use" to "sig",
                    "kty" to "RSA",
                    "n" to "modulus",
                    "e" to "AQAB",
                ),
            ),
        )

        given(jwksService.getJwks(keyName)).willReturn(jwks)

        // when & then
        mockMvc.perform(get("/.well-known/jwks.json").param("keyName", keyName))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.keys[0].kid").value("jwt-key:1"))
            .andExpect(jsonPath("$.keys[0].alg").value("RS256"))
            .andExpect(jsonPath("$.keys[0].use").value("sig"))
            .andExpect(jsonPath("$.keys[0].kty").value("RSA"))
            .andExpect(jsonPath("$.keys[0].n").value("modulus"))
            .andExpect(jsonPath("$.keys[0].e").value("AQAB"))

        verify(jwksService).getJwks(keyName)
    }

    @Test
    @DisplayName("POST /sign 요청 시 JWT signature 응답을 반환한다")
    fun sign() {
        // given
        val request = SignRequest(
            keyName = "jwt-key",
            keyVersion = 1,
            headerB64u = "header-b64u",
            payloadB64u = "payload-b64u",
        )

        val response = SignResponse(kid = "jwt-key:1", alg = "RS256", sigB64u = "signature-b64u")

        given(jwtSigningService.sign(request)).willReturn(response)

        // when & then
        mockMvc.perform(post("/sign").contentType(APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.kid").value("jwt-key:1"))
            .andExpect(jsonPath("$.alg").value("RS256"))
            .andExpect(jsonPath("$.sigB64u").value("signature-b64u"))

        verify(jwtSigningService).sign(request)
    }

    @Test
    @DisplayName("POST /sign 요청 본문이 SignRequest로 변환되어 서비스에 전달된다")
    fun passSignRequestToService() {
        // given
        val request = SignRequest(
            keyName = "oauth-key",
            keyVersion = 7,
            headerB64u = "header",
            payloadB64u = "payload",
        )

        val response = SignResponse(kid = "oauth-key:7", alg = "RS256", sigB64u = "sig")

        given(jwtSigningService.sign(any<SignRequest>()))
            .willReturn(response)

        val captor = argumentCaptor<SignRequest>()

        // when
        mockMvc.perform(post("/sign").contentType(APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk)

        // then
        verify(jwtSigningService).sign(captor.capture())

        val captured = captor.firstValue

        assertThat(captured.keyName).isEqualTo("oauth-key")
        assertThat(captured.keyVersion).isEqualTo(7)
        assertThat(captured.headerB64u).isEqualTo("header")
        assertThat(captured.payloadB64u).isEqualTo("payload")
    }
}
