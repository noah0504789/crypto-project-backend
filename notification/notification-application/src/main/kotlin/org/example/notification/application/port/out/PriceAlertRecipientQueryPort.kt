package org.example.notification.application.port.out

import java.util.UUID

interface PriceAlertRecipientQueryPort {
    fun findReceiverIds(marketCode: String, threshold: String): List<UUID>
}
