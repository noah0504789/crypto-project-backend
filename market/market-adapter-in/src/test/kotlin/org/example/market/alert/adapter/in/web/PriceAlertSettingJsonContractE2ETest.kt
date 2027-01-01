package org.example.market.alert.adapter.`in`.web

import org.example.common.enums.HttpHeaderKey
import org.example.common.test.config.TestBootApplication
import org.example.common.web.exception.GlobalExceptionHandler
import org.example.market.alert.application.port.`in`.PriceAlertSettingCommandUseCase
import org.example.market.alert.application.port.`in`.PriceAlertSettingQueryUseCase
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand.CreatePriceAlertSettingCommand
import org.example.market.alert.application.service.result.MyPriceAlertSettingResult
import org.hamcrest.Matchers.containsInAnyOrder
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.BDDMockito.then
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest
import org.springframework.http.MediaType
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.json.JsonCompareMode
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.math.BigDecimal
import java.util.UUID

@WebMvcTest(PriceAlertSettingController::class)
@ContextConfiguration(
    classes = [TestBootApplication::class, PriceAlertSettingController::class, GlobalExceptionHandler::class],
)
class PriceAlertSettingJsonContractE2ETest(@Autowired private val mockMvc: MockMvc) {

    @MockitoBean
    private lateinit var queries: PriceAlertSettingQueryUseCase

    @MockitoBean
    private lateinit var commands: PriceAlertSettingCommandUseCase

    @Test
    @DisplayName("내 설정 응답 JSON 은 code, enabled, targetChangeRate 만 담는다")
    fun writesSettingsJson() {
        given(queries.getMySettings(USER_ID)).willReturn(listOf(MyPriceAlertSettingResult("KRW-BTC", true, BigDecimal("0.0300"))))

        mockMvc.perform(get("/price-alerts/me").header(HttpHeaderKey.USER_ID_VALUE, USER_ID.toString()))
            .andExpect(status().isOk)
            .andExpect(
                content().json(
                    """{"settings":[{"code":"KRW-BTC","enabled":true,"targetChangeRate":0.0300}]}""",
                    JsonCompareMode.STRICT,
                ),
            )
    }

    @Test
    @DisplayName("enabled 를 빼면 꺼진 설정으로 읽는다")
    fun readsMissingEnabledAsFalse() {
        change("""{"creates":[{"code":"KRW-BTC","targetChangeRate":0.03}]}""").andExpect(status().isNoContent)

        then(commands).should().changeMySettings(
            USER_ID,
            ChangePriceAlertSettingsCommand(
                listOf(CreatePriceAlertSettingCommand("KRW-BTC", false, BigDecimal("0.03"))), listOf(), listOf(),
            ),
        )
    }

    @Test
    @DisplayName("code 와 targetChangeRate 가 빠지면 항목 위치와 함께 오류를 돌려준다")
    fun rejectsMissingFields() {
        change("""{"creates":[{}],"updates":[{"code":"KRW-BTC"}],"deletes":[{}]}""")
            .andExpect(status().isBadRequest)
            .andExpect(
                jsonPath("$.errors[*].path").value(
                    containsInAnyOrder("creates[0].code", "creates[0].targetChangeRate", "updates[0].targetChangeRate", "deletes[0].code"),
                ),
            )
            .andExpect(jsonPath("$.errors[*].code").value(containsInAnyOrder("NotBlank", "NotNull", "NotNull", "NotBlank")))

        then(commands).shouldHaveNoInteractions()
    }

    private fun change(body: String): ResultActions = mockMvc.perform(
        put("/price-alerts/me")
            .header(HttpHeaderKey.USER_ID_VALUE, USER_ID.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body),
    )

    private companion object {
        val USER_ID: UUID = UUID.randomUUID()
    }
}
