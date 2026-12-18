package org.example.market.alert.application.service;

import lombok.RequiredArgsConstructor;
import org.example.market.alert.application.port.in.PriceAlertSettingCommandUseCase;
import org.example.common.time.Clock;
import org.example.market.alert.application.port.out.PriceAlertSettingPersistencePort;
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand;
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand.CreatePriceAlertSettingCommand;
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand.UpdatePriceAlertSettingCommand;
import org.example.market.alert.domain.model.PriceAlertSetting;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PriceAlertSettingCommandService implements PriceAlertSettingCommandUseCase {

    private final PriceAlertSettingPersistencePort priceAlertSettingPersistencePort;

    private final Clock clock;

    @Override
    @Transactional
    public void changeMySettings(UUID userPublicId, ChangePriceAlertSettingsCommand command) {
        if (command.isEmpty()) {
            return;
        }

        if (command.hasDeletes()) {
            deleteSettings(userPublicId, command.deleteCodes());
        }

        if (command.hasUpdates()) {
            updateSettings(userPublicId, command.updates());
        }

        if (command.hasCreates()) {
            createSettings(userPublicId, command.creates());
        }
    }

    private void deleteSettings(UUID userPublicId, List<String> codes) {
        Map<String, PriceAlertSetting> existing = priceAlertSettingPersistencePort.findSettingsByCodes(userPublicId, Set.copyOf(codes));
        List<Long> ids = codes.stream()
                .map(existing::get)
                .filter(Objects::nonNull)
                .map(PriceAlertSetting::getId)
                .toList();

        if (!ids.isEmpty()) {
            priceAlertSettingPersistencePort.deleteAllByIds(ids);
        }
    }

    private void updateSettings(UUID userPublicId, List<UpdatePriceAlertSettingCommand> commands) {
        Set<String> codes = commands.stream()
                .map(UpdatePriceAlertSettingCommand::code)
                .collect(Collectors.toSet());

        Map<String, Long> enabledMarkets = priceAlertSettingPersistencePort.findEnabledMarketIdsByCodes(codes);
        if (enabledMarkets.isEmpty()) {
            return;
        }

        Map<Long, PriceAlertSetting> existing = priceAlertSettingPersistencePort.findSettingsByMarketIds(
                userPublicId,
                Set.copyOf(enabledMarkets.values())
        );
        Set<PriceAlertSetting> changed = new LinkedHashSet<>();
        LocalDateTime now = clock.nowLocalDateTime();

        for (UpdatePriceAlertSettingCommand command : commands) {
            Long marketId = enabledMarkets.get(command.code());
            PriceAlertSetting setting = marketId == null ? null : existing.get(marketId);
            if (setting != null) {
                setting.change(command.enabled(), command.targetChangeRate(), now);
                changed.add(setting);
            }
        }

        if (!changed.isEmpty()) {
            priceAlertSettingPersistencePort.saveAll(List.copyOf(changed));
        }
    }

    private void createSettings(UUID userPublicId, List<CreatePriceAlertSettingCommand> commands) {
        Set<String> codes = commands.stream()
                .map(CreatePriceAlertSettingCommand::code)
                .collect(Collectors.toSet());

        Map<String, Long> enabledMarkets = priceAlertSettingPersistencePort.findEnabledMarketIdsByCodes(codes);
        if (enabledMarkets.isEmpty()) {
            return;
        }

        Map<Long, PriceAlertSetting> existing = priceAlertSettingPersistencePort.findSettingsByMarketIds(
                userPublicId,
                Set.copyOf(enabledMarkets.values())
        );
        List<PriceAlertSetting> created = new ArrayList<>();
        LocalDateTime now = clock.nowLocalDateTime();

        for (CreatePriceAlertSettingCommand command : commands) {
            Long marketId = enabledMarkets.get(command.code());
            if (marketId != null && !existing.containsKey(marketId)) {
                created.add(PriceAlertSetting.create(userPublicId, marketId, command.enabled(), command.targetChangeRate(), now));
            }
        }

        if (!created.isEmpty()) {
            priceAlertSettingPersistencePort.saveAll(created);
        }
    }
}
