package org.example.chat.chatroom.adapter.out.persistence

import org.bson.types.ObjectId
import org.example.chat.infra.properties.ChatCacheRepairProperties
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.data.mongodb.core.query.Criteria
import org.springframework.data.mongodb.core.query.Query
import org.springframework.data.mongodb.core.query.Update
import org.springframework.stereotype.Repository

@Repository
class MongoChatRoomMembershipRepositoryImpl(
    @Qualifier("primaryMongoTemplate") private val primaryMongoTemplate: MongoTemplate,
    private val repairProperties: ChatCacheRepairProperties,
) : MongoChatRoomMembershipRepositoryCustom {

    /**
     * projection 재생성 후보를 빠뜨리지 않도록 사용자의 membership 전체를 읽는다.
     * unread·최신 활동 점수는 방 상태를 함께 읽은 뒤 application 이 계산하고 상한을 적용한다.
     */
    override fun listMemberships(memberId: String): List<MongoChatRoomMembership> {
        val query = Query(Criteria.where("memberId").`is`(memberId))
            .withHint("my_rooms")
            .maxTime(repairProperties.queryTimeout)

        return primaryMongoTemplate.find(query, MongoChatRoomMembership::class.java)
    }

    override fun advanceLastReadSeq(roomId: String, memberId: String, lastMsgReadSeq: Long?) {
        val query = Query.query(Criteria.where("id").`is`(MongoChatRoomMembership.generateId(roomId, memberId)))
        val update = Update()
            .setOnInsert("roomId", ObjectId(roomId))
            .setOnInsert("memberId", memberId)
        if (lastMsgReadSeq != null) {
            update.max("lastMsgReadSeq", lastMsgReadSeq)
        }

        primaryMongoTemplate.upsert(query, update, MongoChatRoomMembership::class.java)
    }
}
