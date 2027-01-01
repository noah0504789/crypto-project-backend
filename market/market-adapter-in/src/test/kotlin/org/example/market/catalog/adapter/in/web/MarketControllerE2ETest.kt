package org.example.market.catalog.adapter.`in`.web

import org.example.common.test.config.TestBootApplication
import org.example.market.catalog.application.port.`in`.MarketQueryUseCase
import org.example.market.catalog.domain.model.Market
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.json.JsonCompareMode
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@WebMvcTest(MarketController::class)
@ContextConfiguration(classes = [TestBootApplication::class, MarketController::class])
class MarketControllerE2ETest(@Autowired private val mockMvc: MockMvc) {

    @MockitoBean
    private lateinit var queries: MarketQueryUseCase

    @Test
    @DisplayName("마켓 목록 JSON 은 활성 여부와 시각을 빼고 다섯 필드만 담는다")
    fun writesMarketsJson() {
        given(queries.getMarkets())
            .willReturn(listOf(Market.rehydrate(1L, "KRW-BTC", "BTC", "비트코인", "Bitcoin", true, null, null)))

        mockMvc.perform(get("/markets"))
            .andExpect(status().isOk)
            .andExpect(
                content().json(
                    """[{"id":1,"marketCode":"KRW-BTC","symbol":"BTC","koreanName":"비트코인","englishName":"Bitcoin"}]""",
                    JsonCompareMode.STRICT,
                ),
            )
    }
}
