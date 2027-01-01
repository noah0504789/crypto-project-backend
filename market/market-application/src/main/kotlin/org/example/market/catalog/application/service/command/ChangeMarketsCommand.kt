package org.example.market.catalog.application.service.command

@JvmRecord
data class ChangeMarketsCommand(
    val creates: List<CreateMarketCommand>,
    val updates: List<UpdateMarketCommand>,
    val deletes: List<DeleteMarketCommand>,
) {

    fun isEmpty(): Boolean = creates.isEmpty() && updates.isEmpty() && deletes.isEmpty()

    fun hasCreates(): Boolean = creates.isNotEmpty()

    fun hasUpdates(): Boolean = updates.isNotEmpty()

    fun hasDeletes(): Boolean = deletes.isNotEmpty()

    fun deleteIds(): List<Long> = deletes.map { it.id }

    data class CreateMarketCommand(
        val marketCode: String,
        val symbol: String,
        val koreanName: String,
        val englishName: String,
        val enabled: Boolean,
    )

    data class UpdateMarketCommand(
        val id: Long,
        val marketCode: String,
        val symbol: String,
        val koreanName: String,
        val englishName: String,
        val enabled: Boolean,
    )

    data class DeleteMarketCommand(val id: Long)
}
