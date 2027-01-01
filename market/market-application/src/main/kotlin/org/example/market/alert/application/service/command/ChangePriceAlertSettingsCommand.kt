package org.example.market.alert.application.service.command

import java.math.BigDecimal

@JvmRecord
data class ChangePriceAlertSettingsCommand(
    val creates: List<CreatePriceAlertSettingCommand>,
    val updates: List<UpdatePriceAlertSettingCommand>,
    val deletes: List<DeletePriceAlertSettingCommand>,
) {

    fun isEmpty(): Boolean = creates.isEmpty() && updates.isEmpty() && deletes.isEmpty()

    fun hasCreates(): Boolean = creates.isNotEmpty()

    fun hasUpdates(): Boolean = updates.isNotEmpty()

    fun hasDeletes(): Boolean = deletes.isNotEmpty()

    fun deleteCodes(): List<String> = deletes.map { it.code }

    @JvmRecord
    data class CreatePriceAlertSettingCommand(
        val code: String,
        val enabled: Boolean,
        val targetChangeRate: BigDecimal,
    )

    @JvmRecord
    data class UpdatePriceAlertSettingCommand(
        val code: String,
        val enabled: Boolean,
        val targetChangeRate: BigDecimal,
    )

    @JvmRecord
    data class DeletePriceAlertSettingCommand(val code: String)
}
