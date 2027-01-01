package org.example.market.alert.adapter.out.persistence

import org.assertj.core.api.Assertions.assertThat
import org.example.common.test.config.TestBootApplication
import org.example.market.alert.application.service.result.MyPriceAlertSettingResult
import org.example.market.alert.domain.model.PriceAlertSetting
import org.example.market.catalog.adapter.out.persistence.JpaMarket
import org.hibernate.Hibernate
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.containers.MySQLContainer
import java.math.BigDecimal
import java.time.LocalDateTime
import java.util.UUID

/** getReferenceById 가 준 프록시를 거쳐도 엔티티 메서드가 실제 행에 적용되는지 확인한다. 클래스나 메서드가 final 이면 깨진다. */
@DataJpaTest(
    properties = [
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "idgen.epoch=2024-01-01T00:00:00Z",
        "idgen.datacenter-id=1",
        "idgen.worker-id=1",
    ],
)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ContextConfiguration(classes = [TestBootApplication::class, PriceAlertSettingQueryCountIntegrationTest.JpaConfig::class])
class PriceAlertSettingProxyUpdateIntegrationTest(
    @Autowired private val em: TestEntityManager,
    @Autowired private val adapter: JpaPriceAlertSettingAdapter,
) {

    @Test
    @DisplayName("프록시로 받은 설정을 수정해도 DB 에 반영된다")
    fun updatesThroughProxy() {
        val market = em.persist(JpaMarket.create("KRW-BTC", "BTC", "비트코인", "Bitcoin", true))
        val saved = em.persist(
            JpaPriceAlertSetting.fromDomain(
                PriceAlertSetting.create(USER_ID, market.id!!, true, BigDecimal("0.0300"), NOW), market,
            ),
        )
        val changed = PriceAlertSetting.rehydrate(saved.id, USER_ID, market.id!!, false, BigDecimal("0.0500"), NOW, NOW)
        em.flush()
        em.clear()

        adapter.saveAll(listOf(changed))
        em.flush()
        em.clear()

        assertThat(adapter.findMySettings(USER_ID))
            .containsExactly(MyPriceAlertSettingResult("KRW-BTC", false, BigDecimal("0.0500")))
    }

    @Test
    @DisplayName("지연 로딩한 마켓은 프록시이고 ID 를 읽어도 초기화되지 않으며, 다른 값은 읽을 때 채워진다")
    fun lazyMarketIsProxy() {
        val market = em.persist(JpaMarket.create("KRW-ETH", "ETH", "이더리움", "Ethereum", true))
        em.flush()
        em.clear()

        val proxy = em.entityManager.getReference(JpaMarket::class.java, market.id)

        assertThat(proxy.id).isEqualTo(market.id)
        assertThat(Hibernate.isInitialized(proxy)).isFalse()
        assertThat(proxy.marketCode).isEqualTo("KRW-ETH")
        assertThat(proxy.isEnabled).isTrue()
    }

    private companion object {
        val USER_ID: UUID = UUID.randomUUID()
        val NOW: LocalDateTime = LocalDateTime.of(2026, 1, 1, 12, 0)
        val MYSQL: MySQLContainer<*> = MySQLContainer("mysql:8.0").withDatabaseName("market").withReuse(true)

        @JvmStatic
        @DynamicPropertySource
        fun mysql(registry: DynamicPropertyRegistry) {
            MYSQL.start()
            registry.add("spring.datasource.url", MYSQL::getJdbcUrl)
            registry.add("spring.datasource.username", MYSQL::getUsername)
            registry.add("spring.datasource.password", MYSQL::getPassword)
        }
    }
}
