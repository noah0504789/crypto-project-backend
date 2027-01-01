package org.example.market.alert.adapter.`in`.web.dto

import jakarta.validation.Valid
import jakarta.validation.constraints.DecimalMax
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand.CreatePriceAlertSettingCommand
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand.DeletePriceAlertSettingCommand
import org.example.market.alert.application.service.command.ChangePriceAlertSettingsCommand.UpdatePriceAlertSettingCommand
import java.math.BigDecimal

// 빠진 값은 null 로 받아 검증 애너테이션이 항목별 오류로 응답하게 한다.
@JvmRecord
data class PriceAlertSettingChangeRequest(
    @field:Valid val creates: List<CreatePriceAlertSettingRequest>?,
    @field:Valid val updates: List<UpdatePriceAlertSettingRequest>?,
    @field:Valid val deletes: List<DeletePriceAlertSettingRequest>?,
) {

    fun toCommand(): ChangePriceAlertSettingsCommand = ChangePriceAlertSettingsCommand(
        creates.orEmpty().map { it.toCommand() },
        updates.orEmpty().map { it.toCommand() },
        deletes.orEmpty().map { it.toCommand() },
    )

    @JvmRecord
    data class CreatePriceAlertSettingRequest(
        @field:NotBlank(message = "{priceAlertSetting.code.notBlank}")
        val code: String?,

        val enabled: Boolean,

        @field:NotNull(message = "{priceAlertSetting.targetChangeRate.notNull}")
        @field:DecimalMin(value = "0.00", message = "{priceAlertSetting.targetChangeRate.min}")
        @field:DecimalMax(value = "1.00", message = "{priceAlertSetting.targetChangeRate.max}")
        val targetChangeRate: BigDecimal?,
    ) {

        fun toCommand(): CreatePriceAlertSettingCommand =
            CreatePriceAlertSettingCommand(code!!, enabled, targetChangeRate!!)
    }

    @JvmRecord
    data class UpdatePriceAlertSettingRequest(
        @field:NotBlank(message = "{priceAlertSetting.code.notBlank}")
        val code: String?,

        val enabled: Boolean,

        @field:NotNull(message = "{priceAlertSetting.targetChangeRate.notNull}")
        @field:DecimalMin(value = "0.00", message = "{priceAlertSetting.targetChangeRate.min}")
        @field:DecimalMax(value = "1.00", message = "{priceAlertSetting.targetChangeRate.max}")
        val targetChangeRate: BigDecimal?,
    ) {

        fun toCommand(): UpdatePriceAlertSettingCommand =
            UpdatePriceAlertSettingCommand(code!!, enabled, targetChangeRate!!)
    }

    @JvmRecord
    data class DeletePriceAlertSettingRequest(
        @field:NotBlank(message = "{priceAlertSetting.code.notBlank}")
        val code: String?,
    ) {

        fun toCommand(): DeletePriceAlertSettingCommand = DeletePriceAlertSettingCommand(code!!)
    }
}
