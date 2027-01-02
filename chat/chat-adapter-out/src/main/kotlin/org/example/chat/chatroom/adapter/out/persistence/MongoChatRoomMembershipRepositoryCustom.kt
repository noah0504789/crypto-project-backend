package org.example.chat.chatroom.adapter.out.persistence

interface MongoChatRoomMembershipRepositoryCustom {

    fun listMemberships(memberId: String): List<MongoChatRoomMembership>

    fun advanceLastReadSeq(roomId: String, memberId: String, lastMsgReadSeq: Long?)
}
