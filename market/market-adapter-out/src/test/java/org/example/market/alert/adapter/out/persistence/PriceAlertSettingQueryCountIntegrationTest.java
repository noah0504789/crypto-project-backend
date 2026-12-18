package org.example.market.alert.adapter.out.persistence;

import org.example.common.id.SnowflakeIdProvider;
import org.example.common.id.properties.IdGenProperties;
import org.example.common.test.config.TestBootApplication;
import org.example.common.time.Clock;
import org.example.market.alert.application.service.PriceAlertSettingCommandService;
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand;
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand.CreatePriceAlertSettingCommand;
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand.DeletePriceAlertSettingCommand;
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand.UpdatePriceAlertSettingCommand;
import org.example.market.alert.application.service.result.MyPriceAlertSettingResult;
import org.example.market.alert.domain.model.PriceAlertSetting;
import org.example.market.catalog.adapter.out.persistence.JpaMarket;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 영속성 컨텍스트를 비운 상태에서 내 설정 목록·설정 변경이 실제로 몇 번, 어떤 SQL 을 내는지 확인한다. */
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.session_factory.statement_inspector=org.example.market.alert.adapter.out.persistence.CapturedSql",
        "idgen.epoch=2024-01-01T00:00:00Z",
        "idgen.datacenter-id=1",
        "idgen.worker-id=1"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ContextConfiguration(classes = {TestBootApplication.class, PriceAlertSettingQueryCountIntegrationTest.JpaConfig.class})
class PriceAlertSettingQueryCountIntegrationTest {

    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("market")
            .withReuse(true);

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final BigDecimal RATE_3 = new BigDecimal("0.0300");
    private static final BigDecimal RATE_5 = new BigDecimal("0.0500");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 1, 1, 12, 0);

    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry registry) {
        MYSQL.start();
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
    }

    @Autowired
    private TestEntityManager em;

    @Autowired
    private JpaPriceAlertSettingAdapter adapter;

    private JpaMarket btc;
    private JpaMarket eth;
    private JpaMarket xrp;

    private PriceAlertSettingCommandService commands;

    @BeforeEach
    void setUp() {
        commands = new PriceAlertSettingCommandService(adapter, fixedClock());
        btc = em.persist(JpaMarket.create("KRW-BTC", "BTC", "비트코인", "Bitcoin", true));
        eth = em.persist(JpaMarket.create("KRW-ETH", "ETH", "이더리움", "Ethereum", true));
        xrp = em.persist(JpaMarket.create("KRW-XRP", "XRP", "리플", "Ripple", false));
    }

    @Test
    @DisplayName("설정이 없으면 조회 한 번으로 끝난다")
    void noSettings_singleSelect() {
        clearContextAndSql();

        List<MyPriceAlertSettingResult> results = adapter.findMySettings(USER_ID);

        assertThat(results).isEmpty();
        assertThat(CapturedSql.selects()).hasSize(1);
    }

    @Test
    @DisplayName("설정이 여러 건이어도 조회 한 번으로 끝나고, 비활성 종목은 빠지며 활성 종목의 꺼진 알림은 그대로 보인다")
    void manySettings_singleSelect() {
        save(USER_ID, btc, true, RATE_3);
        save(USER_ID, eth, false, RATE_5);
        save(USER_ID, xrp, true, RATE_3);
        save(OTHER_USER_ID, btc, true, RATE_5);
        clearContextAndSql();

        List<MyPriceAlertSettingResult> results = adapter.findMySettings(USER_ID);

        assertThat(results).containsExactlyInAnyOrder(
                new MyPriceAlertSettingResult("KRW-BTC", true, RATE_3),
                new MyPriceAlertSettingResult("KRW-ETH", false, RATE_5)
        );
        assertThat(CapturedSql.selects()).hasSize(1);
    }
    @Test
    @DisplayName("기존 설정은 종목 조인 없이 한 번에 조회하고, 결과를 묶는 동안 종목별 추가 SELECT 가 없다")
    void existingSettingsLookup_noMarketJoin() {
        save(USER_ID, btc, true, RATE_3);
        save(USER_ID, eth, true, RATE_3);
        clearContextAndSql();

        Map<Long, PriceAlertSetting> existing = adapter.findSettingsByMarketIds(USER_ID, Set.of(btc.getId(), eth.getId()));

        assertThat(existing).containsOnlyKeys(btc.getId(), eth.getId());
        assertThat(CapturedSql.selects()).singleElement().satisfies(sql -> {
            assertThat(sql).contains("price_alert_setting");
            assertThat(sql).doesNotContain(" join ");
        });
    }

    @Test
    @DisplayName("생성은 이미 있는 종목을 건너뛰고, 같은 종목을 등록한 다른 사용자의 설정은 그대로 둔다")
    void create_skipsExistingAndKeepsOtherUsers() {
        save(USER_ID, btc, true, RATE_3);
        save(OTHER_USER_ID, eth, true, RATE_5);
        clearContextAndSql();

        commands.changeMySettings(USER_ID, new ChangePriceAlertSettingsCommand(
                List.of(new CreatePriceAlertSettingCommand("KRW-BTC", false, RATE_5),
                        new CreatePriceAlertSettingCommand("KRW-ETH", true, RATE_3)),
                List.of(),
                List.of()
        ));
        em.flush();

        assertThat(CapturedSql.selects()).hasSize(2).noneSatisfy(sql -> assertThat(sql).contains("join"));
        em.clear();
        assertThat(adapter.findMySettings(USER_ID)).containsExactlyInAnyOrder(
                new MyPriceAlertSettingResult("KRW-BTC", true, RATE_3),
                new MyPriceAlertSettingResult("KRW-ETH", true, RATE_3)
        );
        assertThat(adapter.findMySettings(OTHER_USER_ID)).containsExactly(new MyPriceAlertSettingResult("KRW-ETH", true, RATE_5));
    }

    @Test
    @DisplayName("수정은 내 기존 설정만 바꾸고 같은 종목의 다른 사용자 설정은 그대로 둔다")
    void update_changesOnlyMine() {
        save(USER_ID, btc, true, RATE_3);
        save(OTHER_USER_ID, btc, true, RATE_3);
        clearContextAndSql();

        commands.changeMySettings(USER_ID, new ChangePriceAlertSettingsCommand(
                List.of(),
                List.of(new UpdatePriceAlertSettingCommand("KRW-BTC", false, RATE_5)),
                List.of()
        ));
        em.flush();
        em.clear();

        assertThat(adapter.findMySettings(USER_ID)).containsExactly(new MyPriceAlertSettingResult("KRW-BTC", false, RATE_5));
        assertThat(adapter.findMySettings(OTHER_USER_ID)).containsExactly(new MyPriceAlertSettingResult("KRW-BTC", true, RATE_3));
    }

    @Test
    @DisplayName("삭제는 비활성 종목의 설정도 지운다(코드 기반 조회 유지)")
    void delete_removesSettingOfDisabledMarket() {
        save(USER_ID, xrp, true, RATE_3);
        save(OTHER_USER_ID, xrp, true, RATE_3);
        clearContextAndSql();

        commands.changeMySettings(USER_ID, new ChangePriceAlertSettingsCommand(
                List.of(),
                List.of(),
                List.of(new DeletePriceAlertSettingCommand("KRW-XRP"))
        ));
        em.flush();
        em.clear();

        assertThat(adapter.findSettingsByCodes(USER_ID, Set.of("KRW-XRP"))).isEmpty();
        assertThat(adapter.findSettingsByCodes(OTHER_USER_ID, Set.of("KRW-XRP"))).containsOnlyKeys("KRW-XRP");
    }
    private void save(UUID userId, JpaMarket market, boolean enabled, BigDecimal rate) {
        em.persist(JpaPriceAlertSetting.fromDomain(PriceAlertSetting.create(userId, market.getId(), enabled, rate, NOW), market));
    }

    private void clearContextAndSql() {
        em.flush();
        em.clear();
        CapturedSql.clear();
    }

    private static Clock fixedClock() {
        return new Clock() {
            @Override
            public long nowMs() {
                return now().toEpochMilli();
            }

            @Override
            public long monotonicTimeNanos() {
                return System.nanoTime();
            }

            @Override
            public Instant now() {
                return Instant.parse("2026-01-01T12:00:00Z");
            }

            @Override
            public LocalDateTime nowLocalDateTime() {
                return NOW;
            }
        };
    }

    @Configuration
    @EntityScan(basePackages = "org.example.market")
    @EnableJpaRepositories(basePackages = "org.example.market")
    @EnableConfigurationProperties(IdGenProperties.class)
    @Import({JpaPriceAlertSettingAdapter.class, SnowflakeIdProvider.class})
    static class JpaConfig {
    }
}
