package org.example.notification.domain.model

@JvmRecord
data class NotificationMessagePart(
    val text: String,
    val bold: Boolean,
    val lineBreakAfter: Boolean,
) {

    companion object {

        @JvmStatic
        fun plain(text: String): NotificationMessagePart = NotificationMessagePart(text, false, false)

        @JvmStatic
        fun bold(text: String): NotificationMessagePart = NotificationMessagePart(text, true, false)
    }
}
