package org.example.market.alert.application.service

import org.example.common.time.Clock
import org.example.market.alert.application.port.`in`.PriceAlertSettingCommandUseCase
import org.example.market.alert.application.port.out.PriceAlertSettingPersistencePort
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand.CreatePriceAlertSettingCommand
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand.UpdatePriceAlertSettingCommand
import org.example.market.alert.domain.model.PriceAlertSetting
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class PriceAlertSettingCommandService(
    private val priceAlertSettingPersistencePort: PriceAlertSettingPersistencePort,
    private val clock: Clock,
) : PriceAlertSettingCommandUseCase {

    @Transactional
    override fun changeMySettings(userPublicId: UUID, command: ChangePriceAlertSettingsCommand) {
        if (command.isEmpty()) return

        if (command.hasDeletes()) deleteSettings(userPublicId, command.deleteCodes())
        if (command.hasUpdates()) updateSettings(userPublicId, command.updates)
        if (command.hasCreates()) createSettings(userPublicId, command.creates)
    }

    private fun deleteSettings(userPublicId: UUID, codes: List<String>) {
        val existing = priceAlertSettingPersistencePort.findSettingsByCodes(userPublicId, codes.toSet())
        val ids = codes.mapNotNull { existing[it]?.id }

        if (ids.isNotEmpty()) {
            priceAlertSettingPersistencePort.deleteAllByIds(ids)
        }
    }

    private fun updateSettings(userPublicId: UUID, commands: List<UpdatePriceAlertSettingCommand>) {
        val codes = commands.map { it.code }.toSet()
        val enabledMarkets = priceAlertSettingPersistencePort.findEnabledMarketIdsByCodes(codes)
        if (enabledMarkets.isEmpty()) return

        val existing = priceAlertSettingPersistencePort.findSettingsByMarketIds(userPublicId, enabledMarkets.values.toSet())
        val now = clock.nowLocalDateTime()

        val changed = commands.mapNotNull { command ->
            enabledMarkets[command.code]
                ?.let { marketId -> existing[marketId] }
                ?.also { setting -> setting.change(command.enabled, command.targetChangeRate, now) }
        }.distinct()

        if (changed.isNotEmpty()) {
            priceAlertSettingPersistencePort.saveAll(changed)
        }
    }

    private fun createSettings(userPublicId: UUID, commands: List<CreatePriceAlertSettingCommand>) {
        val codes = commands.map { it.code }.toSet()
        val enabledMarkets = priceAlertSettingPersistencePort.findEnabledMarketIdsByCodes(codes)
        if (enabledMarkets.isEmpty()) return

        val existing = priceAlertSettingPersistencePort.findSettingsByMarketIds(userPublicId, enabledMarkets.values.toSet())
        val now = clock.nowLocalDateTime()

        val created = commands.mapNotNull { command ->
            enabledMarkets[command.code]
                ?.takeIf { marketId -> marketId !in existing }
                ?.let { marketId ->
                    PriceAlertSetting.create(userPublicId, marketId, command.enabled, command.targetChangeRate, now)
                }
        }

        if (created.isNotEmpty()) {
            priceAlertSettingPersistencePort.saveAll(created)
        }
    }
}
