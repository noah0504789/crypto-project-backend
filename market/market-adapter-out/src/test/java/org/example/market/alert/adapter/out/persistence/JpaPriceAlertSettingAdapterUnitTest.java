package org.example.market.alert.adapter.out.persistence;

import org.example.market.catalog.adapter.out.persistence.JpaMarket;
import org.example.market.catalog.adapter.out.persistence.JpaMarketRepository;
import org.example.market.alert.domain.model.PriceAlertSetting;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
class JpaPriceAlertSettingAdapterUnitTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 12, 0);
    private static final BigDecimal RATE = new BigDecimal("0.03");

    @Mock
    private JpaPriceAlertSettingRepository settingRepository;

    @Mock
    private JpaMarketRepository marketRepository;

    @Captor
    private ArgumentCaptor<List<JpaPriceAlertSetting>> insertedEntities;

    private JpaPriceAlertSettingAdapter sut;

    @BeforeEach
    void setUp() {
        sut = new JpaPriceAlertSettingAdapter(settingRepository, marketRepository);
    }

    @Test
    @DisplayName("코드 묶음을 한 번씩 조회하여 마켓 ID와 도메인 설정으로 매핑한다")
    void findByCodes_shouldMapBatchResults() {
        Set<String> codes = Set.of("KRW-BTC", "KRW-ETH");
        JpaMarket market = market();
        JpaPriceAlertSetting entity = existingEntity(market);
        given(marketRepository.findAllByMarketCodeInAndEnabledTrue(codes)).willReturn(List.of(market));
        given(settingRepository.findAllByUserPublicIdAndMarketCodeIn(USER_ID, codes)).willReturn(List.of(entity));

        assertThat(sut.findEnabledMarketIdsByCodes(codes)).containsOnlyKeys("KRW-BTC").containsEntry("KRW-BTC", 1L);
        assertThat(sut.findSettingsByCodes(USER_ID, codes)).containsOnlyKeys("KRW-BTC").hasEntrySatisfying("KRW-BTC", setting -> {
            assertThat(setting.getId()).isEqualTo(10L);
            assertThat(setting.getMarketId()).isEqualTo(1L);
            assertThat(setting.getUserPublicId()).isEqualTo(USER_ID);
            assertThat(setting.getTargetChangeRate()).isEqualByComparingTo(RATE);
        });
        verify(marketRepository).findAllByMarketCodeInAndEnabledTrue(codes);
        verify(settingRepository).findAllByUserPublicIdAndMarketCodeIn(USER_ID, codes);
        verifyNoMoreInteractions(marketRepository, settingRepository);
    }

    @Test
    @DisplayName("종목 ID 묶음으로 기존 설정을 조회해 종목 ID 별로 매핑한다")
    void findByMarketIds_shouldMapByMarketId() {
        JpaPriceAlertSetting entity = existingEntity(market());
        given(settingRepository.findAllByUserPublicIdAndMarketIdIn(USER_ID, Set.of(1L, 2L))).willReturn(List.of(entity));

        assertThat(sut.findSettingsByMarketIds(USER_ID, Set.of(1L, 2L))).containsOnlyKeys(1L)
                .hasEntrySatisfying(1L, setting -> assertThat(setting.getId()).isEqualTo(10L));
        verifyNoInteractions(marketRepository);
    }

    @Test
    @DisplayName("빈 코드 목록과 빈 저장 목록은 저장소를 호출하지 않는다")
    void emptyBatches_shouldAvoidRepositoryCalls() {
        assertThat(sut.findEnabledMarketIdsByCodes(Set.of())).isEmpty();
        assertThat(sut.findSettingsByCodes(USER_ID, Set.of())).isEmpty();
        assertThat(sut.findSettingsByMarketIds(USER_ID, Set.of())).isEmpty();
        sut.saveAll(List.of());

        verifyNoInteractions(marketRepository, settingRepository);
    }

    @Test
    @DisplayName("신규 설정은 한 묶음으로 저장하고 기존 엔티티에 도메인 변경을 반영한다")
    void saveAll_shouldInsertNewEntitiesAndApplyChangesToExistingEntities() {
        JpaMarket market = market();
        JpaPriceAlertSetting existing = existingEntity(market);
        PriceAlertSetting changed = existing.toDomain();
        changed.change(false, BigDecimal.ONE, NOW);
        PriceAlertSetting created = PriceAlertSetting.create(USER_ID, 1L, true, RATE, NOW);
        given(marketRepository.getReferenceById(1L)).willReturn(market);
        given(settingRepository.getReferenceById(10L)).willReturn(existing);

        sut.saveAll(List.of(created, changed));

        verify(settingRepository).saveAll(insertedEntities.capture());
        assertThat(insertedEntities.getValue()).singleElement().satisfies(entity -> {
            assertThat(entity.getId()).isNull();
            assertThat(entity.getUserPublicId()).isEqualTo(USER_ID);
            assertThat(entity.getMarket()).isSameAs(market);
            assertThat(entity.isEnabled()).isTrue();
            assertThat(entity.getTargetChangeRate()).isEqualByComparingTo(RATE);
        });
        assertThat(existing.isEnabled()).isFalse();
        assertThat(existing.getTargetChangeRate()).isEqualByComparingTo(BigDecimal.ONE);
        verify(marketRepository).getReferenceById(1L);
        verify(settingRepository).getReferenceById(10L);
        verifyNoMoreInteractions(marketRepository, settingRepository);
    }

    @Test
    @DisplayName("설정 ID 목록을 일괄 삭제한다")
    void deleteAllByIds_shouldDelegateBatchDelete() {
        sut.deleteAllByIds(List.of(10L, 20L));

        verify(settingRepository).deleteAllByIdInBatch(List.of(10L, 20L));
        verifyNoMoreInteractions(marketRepository, settingRepository);
    }

    private JpaMarket market() {
        JpaMarket market = JpaMarket.create("KRW-BTC", "BTC", "비트코인", "Bitcoin", true);
        ReflectionTestUtils.setField(market, "id", 1L);
        return market;
    }

    private JpaPriceAlertSetting existingEntity(JpaMarket market) {
        PriceAlertSetting setting = PriceAlertSetting.create(USER_ID, market.getId(), true, RATE, NOW);
        JpaPriceAlertSetting entity = JpaPriceAlertSetting.fromDomain(setting, market);
        ReflectionTestUtils.setField(entity, "id", 10L);
        return entity;
    }
}
