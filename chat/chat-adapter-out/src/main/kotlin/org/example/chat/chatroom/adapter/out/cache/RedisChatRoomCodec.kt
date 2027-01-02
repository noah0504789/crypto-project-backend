package org.example.chat.chatroom.adapter.out.cache

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import org.example.chat.chatroom.domain.model.ChatRoomCategory
import org.example.common.redis.codec.RedisCodecSupport
import org.example.common.redis.codec.RedisHashCodec
import org.springframework.stereotype.Component

@Component
class RedisChatRoomCodec(private val objectMapper: ObjectMapper) : RedisHashCodec<RedisChatRoom> {

    override fun read(source: Map<String, String>?): RedisChatRoom? {
        if (source.isNullOrEmpty()) {
            return null
        }

        val msgCnt = RedisCodecSupport.parseLongOrDefault(source["msg_cnt"], 0L)
        return RedisChatRoom(
            id = RedisCodecSupport.nullable(source["id"]),
            hostId = RedisCodecSupport.nullable(source["host_id"]),
            title = RedisCodecSupport.nullable(source["title"]),
            description = RedisCodecSupport.nullable(source["description"]),
            category = RedisCodecSupport.parseEnum(source["category"], ChatRoomCategory::class.java),
            memberIds = RedisCodecSupport.fromJson(
                objectMapper,
                source["member_ids"],
                object : TypeReference<LinkedHashSet<String>>() {},
                linkedSetOf(),
            ),
            msgCnt = msgCnt,
            lastMsgSeq = RedisCodecSupport.parseLongOrDefault(source["last_msg_seq"], msgCnt),
            createdAt = RedisCodecSupport.parseInstant(source["created_at"]),
        )
    }

    override fun write(value: RedisChatRoom): Map<String, String> = linkedMapOf(
        "id" to RedisCodecSupport.str(value.id),
        "host_id" to RedisCodecSupport.str(value.hostId),
        "title" to RedisCodecSupport.str(value.title),
        "description" to RedisCodecSupport.str(value.description),
        "category" to value.category?.name.orEmpty(),
        "member_ids" to RedisCodecSupport.toJson(objectMapper, value.memberIds),
        "msg_cnt" to (value.msgCnt ?: 0L).toString(),
        "last_msg_seq" to (value.lastMsgSeq ?: 0L).toString(),
        "created_at" to RedisCodecSupport.str(value.createdAt),
    )

    override fun writePartial(updated: Map<String, Any?>): Map<String, String> = buildMap {
        updated.forEach { (key, value) ->
            when (key) {
                "hostId" -> put("host_id", RedisCodecSupport.str(value))
                "memberIds", "member_ids" -> put("member_ids", RedisCodecSupport.toJson(objectMapper, value))
                "msgCnt" -> put("msg_cnt", RedisCodecSupport.str(value))
                "lastMsgSeq" -> put("last_msg_seq", RedisCodecSupport.str(value))
                "createdAt" -> put("created_at", RedisCodecSupport.str(value))
                else -> put(key, if (value is ChatRoomCategory) value.name else RedisCodecSupport.str(value))
            }
        }
    }
}
