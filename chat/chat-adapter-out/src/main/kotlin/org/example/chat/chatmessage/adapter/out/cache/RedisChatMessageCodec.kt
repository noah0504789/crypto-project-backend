package org.example.chat.chatmessage.adapter.out.cache

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.ObjectMapper
import org.example.chat.chatmessage.domain.model.ChatMessage
import org.example.chat.exception.ChatCacheException
import org.example.common.redis.codec.RedisValueCodec
import org.springframework.stereotype.Component

@Component
class RedisChatMessageCodec(private val objectMapper: ObjectMapper) : RedisValueCodec<ChatMessage> {

    override fun write(value: ChatMessage): String =
        try {
            objectMapper.writeValueAsString(value)
        } catch (e: JsonProcessingException) {
            throw ChatCacheException("[redis] chatmessage 직렬화 실패", e)
        }

    override fun read(source: String): ChatMessage =
        try {
            objectMapper.readValue(source, ChatMessage::class.java)
        } catch (e: JsonProcessingException) {
            throw ChatCacheException("[redis] chatmessage 직렬화 실패", e)
        }
}
