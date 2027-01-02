package org.example.chat.infra.interceptor

import org.springframework.integration.config.GlobalChannelInterceptor
import org.springframework.messaging.Message
import org.springframework.messaging.MessageChannel
import org.springframework.messaging.support.ChannelInterceptor
import org.springframework.stereotype.Component

@GlobalChannelInterceptor(patterns = ["*Producer*", "*Consumer*"])
@Component
class LoggingInterceptor : ChannelInterceptor {

    override fun postSend(message: Message<*>, channel: MessageChannel, sent: Boolean) {
        // 임시 비활성: 메시지마다 찍혀 로그가 과다하다. 필요 시 채널 이름·transaction_id·payload 를 debug 로 남긴다.
    }
}
