package org.example.market.alert.application.port.`in`

import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand
import java.util.UUID

interface PriceAlertSettingCommandUseCase {
    fun changeMySettings(userPublicId: UUID, command: ChangePriceAlertSettingsCommand)
}
