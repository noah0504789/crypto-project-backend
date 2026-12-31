package org.example.marketdetection.infra.config

import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.example.marketdetection.application.dto.PricePoint
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.kafka.support.serializer.JsonSerde

class PricePointStoreFormatUnitTest {

    @Test
    @DisplayName("state store 저장 형식을 유지해 배포 전에 저장된 시세를 그대로 읽는다")
    fun keepsStoredJsonFormat() {
        val stored = """{"price":100.5,"timestamp":1000}"""

        JsonSerde(PricePoint::class.java).use { serde ->
            val pricePoint = serde.deserializer().deserialize("store", stored.toByteArray())
            val written = serde.serializer().serialize("store", PricePoint(100.5, 1_000L))

            assertThat(pricePoint).isEqualTo(PricePoint(100.5, 1_000L))
            assertThat(ObjectMapper().readTree(written)).isEqualTo(ObjectMapper().readTree(stored))
        }
    }
}
