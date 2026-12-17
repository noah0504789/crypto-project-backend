package org.example.chat.chatroom.application.properties;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** 닫힌 방 정리 스케줄러가 한 번에 정리하는 방 수. */
@Validated
@ConfigurationProperties(prefix = "chat.room-cleanup")
public record ChatRoomCleanupProperties(@Positive Integer batchSize) {
}
