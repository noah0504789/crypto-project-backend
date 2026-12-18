package org.example.market.alert.application.service;

import org.example.common.time.Clock;
import org.example.market.alert.application.port.out.PriceAlertSettingPersistencePort;
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand;
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand.CreatePriceAlertSettingCommand;
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand.DeletePriceAlertSettingCommand;
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand.UpdatePriceAlertSettingCommand;
import org.example.market.alert.domain.model.PriceAlertSetting;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
class PriceAlertSettingCommandServiceUnitTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 1, 1, 0, 0);
    private static final BigDecimal INITIAL_RATE = new BigDecimal("0.03");
    private static final BigDecimal NEW_RATE = new BigDecimal("0.05");

    @Mock
    private PriceAlertSettingPersistencePort persistencePort;

    @Mock
    private Clock clock;

    @Captor
    private ArgumentCaptor<List<PriceAlertSetting>> savedSettings;

    private PriceAlertSettingCommandService sut;

    @BeforeEach
    void setUp() {
        sut = new PriceAlertSettingCommandService(persistencePort, clock);
        org.mockito.Mockito.lenient().when(clock.nowLocalDateTime()).thenReturn(CREATED_AT.plusDays(1));
    }

    @Test
    @DisplayName("빈 요청은 저장소를 사용하지 않는다")
    void changeMySettings_shouldIgnoreEmptyRequest() {
        sut.changeMySettings(USER_ID, new ChangePriceAlertSettingsCommand(List.of(), List.of(), List.of()));

        verifyNoInteractions(persistencePort);
    }

    @Test
    @DisplayName("없는 마켓과 비활성 마켓 및 이미 설정이 있는 마켓은 생성에서 제외한다(기존 설정은 활성 종목 ID 로 조회)")
    void changeMySettings_shouldCreateOnlyEnabledMarketsWithoutSettings() {
        Set<String> codes = Set.of("KRW-BTC", "KRW-ETH", "KRW-XRP", "KRW-UNKNOWN");
        given(persistencePort.findEnabledMarketIdsByCodes(codes)).willReturn(Map.of("KRW-BTC", 1L, "KRW-ETH", 2L));
        given(persistencePort.findSettingsByMarketIds(USER_ID, Set.of(1L, 2L))).willReturn(Map.of(2L, existingSetting(2L)));
        List<CreatePriceAlertSettingCommand> creates = List.of(
                new CreatePriceAlertSettingCommand("KRW-BTC", true, NEW_RATE),
                new CreatePriceAlertSettingCommand("KRW-ETH", true, NEW_RATE),
                new CreatePriceAlertSettingCommand("KRW-XRP", true, NEW_RATE),
                new CreatePriceAlertSettingCommand("KRW-UNKNOWN", true, NEW_RATE)
        );

        sut.changeMySettings(USER_ID, new ChangePriceAlertSettingsCommand(creates, List.of(), List.of()));

        verify(persistencePort).findEnabledMarketIdsByCodes(codes);
        verify(persistencePort).findSettingsByMarketIds(USER_ID, Set.of(1L, 2L));
        verify(persistencePort).saveAll(savedSettings.capture());
        assertThat(savedSettings.getValue()).singleElement().satisfies(setting -> {
            assertThat(setting.getCreatedAt()).isEqualTo(CREATED_AT.plusDays(1));
            assertThat(setting.getId()).isNull();
            assertThat(setting.getUserPublicId()).isEqualTo(USER_ID);
            assertThat(setting.getMarketId()).isEqualTo(1L);
            assertThat(setting.isEnabled()).isTrue();
            assertThat(setting.getTargetChangeRate()).isEqualByComparingTo(NEW_RATE);
        });
        verifyNoMoreInteractions(persistencePort);
    }

    @Test
    @DisplayName("활성 마켓의 기존 설정만 변경하고 반복 갱신은 마지막 값을 반영한다")
    void changeMySettings_shouldUpdateOnlyExistingSettingsForEnabledMarkets() {
        Set<String> codes = Set.of("KRW-BTC", "KRW-ETH", "KRW-XRP", "KRW-UNKNOWN");
        PriceAlertSetting btc = existingSetting(1L);
        PriceAlertSetting inactive = existingSetting(3L);
        given(persistencePort.findEnabledMarketIdsByCodes(codes)).willReturn(Map.of("KRW-BTC", 1L, "KRW-ETH", 2L));
        given(persistencePort.findSettingsByMarketIds(USER_ID, Set.of(1L, 2L))).willReturn(Map.of(1L, btc));
        List<UpdatePriceAlertSettingCommand> updates = List.of(
                new UpdatePriceAlertSettingCommand("KRW-BTC", true, BigDecimal.ZERO),
                new UpdatePriceAlertSettingCommand("KRW-ETH", false, NEW_RATE),
                new UpdatePriceAlertSettingCommand("KRW-XRP", false, NEW_RATE),
                new UpdatePriceAlertSettingCommand("KRW-UNKNOWN", false, NEW_RATE),
                new UpdatePriceAlertSettingCommand("KRW-BTC", false, NEW_RATE)
        );

        sut.changeMySettings(USER_ID, new ChangePriceAlertSettingsCommand(List.of(), updates, List.of()));

        verify(persistencePort).findEnabledMarketIdsByCodes(codes);
        verify(persistencePort).findSettingsByMarketIds(USER_ID, Set.of(1L, 2L));
        verify(persistencePort).saveAll(List.of(btc));
        assertThat(btc.isEnabled()).isFalse();
        assertThat(btc.getTargetChangeRate()).isEqualByComparingTo(NEW_RATE);
        assertThat(btc.getUpdatedAt()).isEqualTo(CREATED_AT.plusDays(1));
        assertThat(inactive.isEnabled()).isTrue();
        assertThat(inactive.getTargetChangeRate()).isEqualByComparingTo(INITIAL_RATE);
        verifyNoMoreInteractions(persistencePort);
    }

    @Test
    @DisplayName("같은 코드가 여러 작업에 있으면 삭제 후 다시 조회하여 갱신과 생성을 처리한다")
    void changeMySettings_shouldPreserveDeleteUpdateCreateOrder() {
        Set<String> deleteCodes = Set.of("KRW-BTC", "KRW-UNKNOWN");
        Set<String> updateCodes = Set.of("KRW-BTC", "KRW-ETH");
        Set<String> createCodes = Set.of("KRW-BTC");
        PriceAlertSetting eth = existingSetting(2L);
        given(persistencePort.findSettingsByCodes(USER_ID, deleteCodes)).willReturn(Map.of("KRW-BTC", existingSetting(1L)));
        given(persistencePort.findEnabledMarketIdsByCodes(updateCodes)).willReturn(Map.of("KRW-BTC", 1L, "KRW-ETH", 2L));
        given(persistencePort.findSettingsByMarketIds(USER_ID, Set.of(1L, 2L))).willReturn(Map.of(2L, eth));
        given(persistencePort.findEnabledMarketIdsByCodes(createCodes)).willReturn(Map.of("KRW-BTC", 1L));
        given(persistencePort.findSettingsByMarketIds(USER_ID, Set.of(1L))).willReturn(Map.of());
        ChangePriceAlertSettingsCommand command = new ChangePriceAlertSettingsCommand(
                List.of(new CreatePriceAlertSettingCommand("KRW-BTC", true, NEW_RATE)),
                List.of(new UpdatePriceAlertSettingCommand("KRW-BTC", false, NEW_RATE),
                        new UpdatePriceAlertSettingCommand("KRW-ETH", false, NEW_RATE)),
                List.of(new DeletePriceAlertSettingCommand("KRW-BTC"), new DeletePriceAlertSettingCommand("KRW-UNKNOWN"))
        );

        sut.changeMySettings(USER_ID, command);

        InOrder inOrder = inOrder(persistencePort);
        inOrder.verify(persistencePort).findSettingsByCodes(USER_ID, deleteCodes);
        inOrder.verify(persistencePort).deleteAllByIds(List.of(11L));
        inOrder.verify(persistencePort).findEnabledMarketIdsByCodes(updateCodes);
        inOrder.verify(persistencePort).findSettingsByMarketIds(USER_ID, Set.of(1L, 2L));
        inOrder.verify(persistencePort).saveAll(List.of(eth));
        inOrder.verify(persistencePort).findEnabledMarketIdsByCodes(createCodes);
        inOrder.verify(persistencePort).findSettingsByMarketIds(USER_ID, Set.of(1L));
        inOrder.verify(persistencePort).saveAll(savedSettings.capture());
        assertThat(savedSettings.getValue()).singleElement().satisfies(setting -> {
            assertThat(setting.getId()).isNull();
            assertThat(setting.getMarketId()).isEqualTo(1L);
        });
        verifyNoMoreInteractions(persistencePort);
    }

    @Test
    @DisplayName("저장하거나 삭제할 설정이 없으면 쓰기 포트를 호출하지 않고, 활성 종목이 없으면 기존 설정 조회도 생략한다")
    void changeMySettings_shouldAvoidWritesWhenAllItemsAreSkipped() {
        Set<String> codes = Set.of("KRW-UNKNOWN");
        given(persistencePort.findSettingsByCodes(USER_ID, codes)).willReturn(Map.of());
        given(persistencePort.findEnabledMarketIdsByCodes(codes)).willReturn(Map.of());
        ChangePriceAlertSettingsCommand command = new ChangePriceAlertSettingsCommand(
                List.of(new CreatePriceAlertSettingCommand("KRW-UNKNOWN", true, NEW_RATE)),
                List.of(new UpdatePriceAlertSettingCommand("KRW-UNKNOWN", true, NEW_RATE)),
                List.of(new DeletePriceAlertSettingCommand("KRW-UNKNOWN"))
        );

        sut.changeMySettings(USER_ID, command);

        verify(persistencePort).findSettingsByCodes(USER_ID, codes);
        verify(persistencePort, times(2)).findEnabledMarketIdsByCodes(codes);
        verifyNoMoreInteractions(persistencePort);
    }

    @Test
    @DisplayName("삭제가 실패하면 예외를 전파하고 다음 작업을 수행하지 않는다")
    void changeMySettings_shouldStopAfterDeleteFailure() {
        Set<String> codes = Set.of("KRW-BTC");
        given(persistencePort.findSettingsByCodes(USER_ID, codes)).willReturn(Map.of("KRW-BTC", existingSetting(1L)));
        RuntimeException error = new IllegalStateException("delete failed");
        doThrow(error).when(persistencePort).deleteAllByIds(List.of(11L));
        ChangePriceAlertSettingsCommand command = new ChangePriceAlertSettingsCommand(
                List.of(new CreatePriceAlertSettingCommand("KRW-BTC", true, NEW_RATE)),
                List.of(new UpdatePriceAlertSettingCommand("KRW-BTC", true, NEW_RATE)),
                List.of(new DeletePriceAlertSettingCommand("KRW-BTC"))
        );

        assertThatThrownBy(() -> sut.changeMySettings(USER_ID, command)).isSameAs(error);

        verify(persistencePort).findSettingsByCodes(USER_ID, codes);
        verify(persistencePort).deleteAllByIds(List.of(11L));
        verifyNoMoreInteractions(persistencePort);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("갱신 또는 생성 저장이 실패하면 예외를 전파하고 다음 작업을 중단한다")
    void changeMySettings_shouldPropagateSaveFailure(boolean updateRequested) {
        Set<String> updateCodes = Set.of("KRW-BTC");
        Set<String> createCodes = Set.of("KRW-ETH");
        Set<String> attemptedCodes = updateRequested ? updateCodes : createCodes;
        Map<String, Long> enabled = updateRequested ? Map.of("KRW-BTC", 1L) : Map.of("KRW-ETH", 2L);
        Set<Long> attemptedIds = updateRequested ? Set.of(1L) : Set.of(2L);
        Map<Long, PriceAlertSetting> existing = updateRequested ? Map.of(1L, existingSetting(1L)) : Map.of();
        given(persistencePort.findEnabledMarketIdsByCodes(attemptedCodes)).willReturn(enabled);
        given(persistencePort.findSettingsByMarketIds(USER_ID, attemptedIds)).willReturn(existing);
        RuntimeException error = new IllegalStateException("save failed");
        doThrow(error).when(persistencePort).saveAll(anyList());
        List<UpdatePriceAlertSettingCommand> updates = updateRequested
                ? List.of(new UpdatePriceAlertSettingCommand("KRW-BTC", true, NEW_RATE))
                : List.of();
        ChangePriceAlertSettingsCommand command = new ChangePriceAlertSettingsCommand(
                List.of(new CreatePriceAlertSettingCommand("KRW-ETH", true, NEW_RATE)), updates, List.of()
        );

        assertThatThrownBy(() -> sut.changeMySettings(USER_ID, command)).isSameAs(error);

        verify(persistencePort).findEnabledMarketIdsByCodes(attemptedCodes);
        verify(persistencePort).findSettingsByMarketIds(USER_ID, attemptedIds);
        verify(persistencePort).saveAll(anyList());
        verifyNoMoreInteractions(persistencePort);
    }

    private PriceAlertSetting existingSetting(long marketId) {
        return PriceAlertSetting.rehydrate(marketId + 10L, USER_ID, marketId, true, INITIAL_RATE, CREATED_AT, CREATED_AT);
    }
}
