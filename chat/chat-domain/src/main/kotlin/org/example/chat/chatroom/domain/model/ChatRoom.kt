package org.example.chat.chatroom.domain.model

import org.example.chat.chatmessage.domain.model.ChatMessage
import org.example.chat.chatroom.domain.exception.ChatRoomAccessDeniedException
import org.example.chat.chatroom.domain.exception.ChatRoomHostMismatchException
import org.example.chat.chatroom.domain.exception.ChatRoomMembershipNotFoundException
import org.example.common.time.ServiceTimeConverter
import java.time.Instant
import java.time.LocalDateTime
import java.util.Collections

// Redis 방 hash 에 일부 값만 있을 수 있어 ID 를 포함한 대부분의 값이 비어 있을 수 있다.
class ChatRoom private constructor(
    val id: String?,
    val hostId: String? = null,
    val title: String? = null,
    val description: String? = null,
    val category: ChatRoomCategory?,
    private val members: MutableSet<String> = mutableSetOf(),
    val msgCnt: Long?,
    val lastMsgSeq: Long,
    val lastMsgId: String? = null,
    val lastMsgContent: String? = null,
    val lastMsgCreatedAt: Instant? = null,
    val createdAt: LocalDateTime?,
) {

    val memberIds: Set<String>
        get() = Collections.unmodifiableSet(members)

    fun popularity(): Double = (msgCnt ?: 0L) * MSG_COUNT_WEIGHT

    fun memberCount(): Int = members.size

    fun lastMsgCreatedAtMs(): Long = lastMsgCreatedAt?.toEpochMilli() ?: 0L

    fun createdAtInstant(): Instant? = ServiceTimeConverter.toInstant(createdAt)

    fun validateWritable(writerId: String?) {
        if (writerId.isNullOrBlank() || writerId !in members) {
            throw ChatRoomMembershipNotFoundException(id, writerId)
        }
    }

    fun validateHost(myUserId: String?) {
        if (myUserId.isNullOrBlank() || hostId != myUserId) {
            throw ChatRoomHostMismatchException(id, myUserId)
        }
    }

    fun validateMember(myUserId: String?) {
        if (myUserId.isNullOrBlank() || myUserId !in members) {
            throw ChatRoomAccessDeniedException(id, myUserId)
        }
    }

    fun addMember(memberId: String): Boolean = members.add(memberId)

    fun removeMember(memberId: String): Boolean = members.remove(memberId)

    fun hasNoMembers(): Boolean = members.isEmpty()

    fun isLastMember(memberId: String): Boolean = members.size == 1 && memberId in members

    fun hasUnread(lastReadSeq: Long?): Boolean = (lastReadSeq ?: 0L) < lastMsgSeq

    override fun equals(other: Any?): Boolean =
        this === other || (other is ChatRoom && id != null && id == other.id)

    override fun hashCode(): Int = id.hashCode()

    companion object {

        private const val MSG_COUNT_WEIGHT = 1.0

        @JvmStatic
        fun create(
            id: String,
            hostId: String,
            title: String?,
            description: String?,
            category: ChatRoomCategory,
            createdAt: LocalDateTime,
        ): ChatRoom = ChatRoom(
            id = id,
            hostId = hostId,
            title = title,
            description = description,
            category = category,
            members = mutableSetOf(hostId),
            msgCnt = 0L,
            lastMsgSeq = 0L,
            createdAt = createdAt,
        )

        @JvmStatic
        fun rehydrate(id: String?, category: ChatRoomCategory?, createdAt: LocalDateTime?): ChatRoom =
            ChatRoom(id = id, category = category, msgCnt = 0L, lastMsgSeq = 0L, createdAt = createdAt)

        @JvmStatic
        fun rehydrate(
            id: String?,
            hostId: String?,
            title: String?,
            description: String?,
            category: ChatRoomCategory?,
            memberIds: Set<String>?,
            msgCnt: Long?,
            createdAt: LocalDateTime?,
        ): ChatRoom = rehydrate(id, hostId, title, description, category, memberIds, msgCnt, msgCnt, createdAt)

        @JvmStatic
        fun rehydrate(
            id: String?,
            hostId: String?,
            title: String?,
            description: String?,
            category: ChatRoomCategory?,
            memberIds: Set<String>?,
            msgCnt: Long?,
            lastMsgSeq: Long?,
            createdAt: LocalDateTime?,
        ): ChatRoom = ChatRoom(
            id = id,
            hostId = hostId,
            title = title,
            description = description,
            category = category,
            members = memberIds.orEmpty().toMutableSet(),
            msgCnt = msgCnt,
            lastMsgSeq = lastMsgSeq ?: msgCnt ?: 0L,
            createdAt = createdAt,
        )

        @JvmStatic
        fun rehydrateWithLatest(
            id: String?,
            hostId: String?,
            title: String?,
            description: String?,
            category: ChatRoomCategory?,
            memberIds: Set<String>?,
            msgCnt: Long?,
            lastMsgId: String?,
            lastMsgContent: String?,
            lastMsgCreatedAt: Instant?,
            createdAt: LocalDateTime?,
        ): ChatRoom = rehydrateWithLatest(
            id, hostId, title, description, category, memberIds, msgCnt, msgCnt,
            lastMsgId, lastMsgContent, lastMsgCreatedAt, createdAt,
        )

        @JvmStatic
        fun rehydrateWithLatest(
            id: String?,
            hostId: String?,
            title: String?,
            description: String?,
            category: ChatRoomCategory?,
            memberIds: Set<String>?,
            msgCnt: Long?,
            lastMsgSeq: Long?,
            lastMsgId: String?,
            lastMsgContent: String?,
            lastMsgCreatedAt: Instant?,
            createdAt: LocalDateTime?,
        ): ChatRoom = ChatRoom(
            id = id,
            hostId = hostId,
            title = title,
            description = description,
            category = category,
            members = memberIds.orEmpty().toMutableSet(),
            msgCnt = msgCnt,
            lastMsgSeq = lastMsgSeq ?: msgCnt ?: 0L,
            lastMsgId = lastMsgId.orEmpty(),
            lastMsgContent = lastMsgContent.orEmpty(),
            lastMsgCreatedAt = lastMsgCreatedAt,
            createdAt = createdAt,
        )

        @JvmStatic
        fun rehydrateWithLatest(
            id: String?,
            hostId: String?,
            title: String?,
            description: String?,
            category: ChatRoomCategory?,
            memberIds: Set<String>?,
            msgCnt: Long?,
            latest: ChatMessage?,
            createdAt: LocalDateTime?,
        ): ChatRoom = rehydrateWithLatest(
            id, hostId, title, description, category, memberIds, msgCnt, msgCnt, latest, createdAt,
        )

        @JvmStatic
        fun rehydrateWithLatest(
            id: String?,
            hostId: String?,
            title: String?,
            description: String?,
            category: ChatRoomCategory?,
            memberIds: Set<String>?,
            msgCnt: Long?,
            lastMsgSeq: Long?,
            latest: ChatMessage?,
            createdAt: LocalDateTime?,
        ): ChatRoom = rehydrateWithLatest(
            id, hostId, title, description, category, memberIds, msgCnt, lastMsgSeq,
            latest?.id, latest?.content, latest?.createdAtInstant(), createdAt,
        )
    }
}
