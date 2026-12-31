package org.example.configserver.jwks.adapter.`in`

import org.example.configserver.jwks.JwksService
import org.example.configserver.sign.JwtSigningService
import org.example.configserver.sign.dto.SignRequest
import org.example.configserver.sign.dto.SignResponse
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import org.springframework.http.MediaType.APPLICATION_JSON
import org.springframework.test.json.JsonCompareMode
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders

class SignApiJsonFormatTest {

    private val jwtSigningService: JwtSigningService = mock(JwtSigningService::class.java)
    private val mockMvc: MockMvc = MockMvcBuilders
        .standaloneSetup(JwksController(mock(JwksService::class.java), jwtSigningService))
        .addPlaceholderValue("api-path.jwks", "/.well-known/jwks.json")
        .addPlaceholderValue("api-path.sign", "/sign")
        .build()

    @Test
    @DisplayName("서명 요청과 응답의 JSON 필드 이름을 유지한다")
    fun keepsRequestAndResponseFields() {
        given(jwtSigningService.sign(SignRequest("jwt-key", 1, "header", "payload")))
            .willReturn(SignResponse("jwt-key:1", "RS256", "signature"))

        sign("""{"keyName":"jwt-key","keyVersion":1,"headerB64u":"header","payloadB64u":"payload"}""")
            .andExpect(content().json("""{"kid":"jwt-key:1","alg":"RS256","sigB64u":"signature"}""", JsonCompareMode.STRICT))
    }

    @Test
    @DisplayName("키 버전이 없는 서명 요청도 받는다")
    fun acceptsMissingKeyVersion() {
        given(jwtSigningService.sign(SignRequest("jwt-key", null, "header", "payload")))
            .willReturn(SignResponse("jwt-key:3", "RS256", "signature"))

        sign("""{"keyName":"jwt-key","headerB64u":"header","payloadB64u":"payload"}""")
            .andExpect(content().json("""{"kid":"jwt-key:3","alg":"RS256","sigB64u":"signature"}""", JsonCompareMode.STRICT))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            """{"headerB64u":"header","payloadB64u":"payload"}""",
            """{"keyName":"jwt-key","payloadB64u":"payload"}""",
            """{"keyName":"jwt-key","headerB64u":"header"}""",
        ],
    )
    @DisplayName("필수 값이 빠진 서명 요청은 서명하지 않고 400으로 거절한다")
    fun rejectsMissingRequiredFields(body: String) {
        sign(body).andExpect(status().isBadRequest)

        verifyNoInteractions(jwtSigningService)
    }

    private fun sign(body: String): ResultActions =
        mockMvc.perform(post("/sign").contentType(APPLICATION_JSON).content(body))
}
