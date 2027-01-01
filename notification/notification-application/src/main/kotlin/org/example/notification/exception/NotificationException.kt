package org.example.notification.exception

import org.example.common.exception.InfrastructureException

open class NotificationException(message: String, cause: Throwable?) : InfrastructureException(message, cause)
