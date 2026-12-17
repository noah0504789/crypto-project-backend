package org.example.chat.chatmessage.adapter.in.stream;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class ChatConsumerErrorConfig {

    // Message persistence and its DLQ share one replica set. Never skip an unrecorded batch.
    @Bean
    public DefaultErrorHandler chatConsumerErrorHandler() {
        return new DefaultErrorHandler(new FixedBackOff(3000L, FixedBackOff.UNLIMITED_ATTEMPTS));
    }
}
