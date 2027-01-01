package org.example.notification.application.exception

import org.example.notification.exception.NotificationException

open class NotificationPersistException(message: String, cause: Throwable?) : NotificationException(message, cause)
