package org.example.market.alert.application.port.in;

import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand;

import java.util.UUID;

public interface PriceAlertSettingCommandUseCase {

    void changeMySettings(UUID userPublicId, ChangePriceAlertSettingsCommand command);
}
