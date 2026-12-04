package org.example.chat.chatroom.adapter.out.persistence;

import java.util.List;

public interface MongoChatRoomMembershipRepositoryCustom {

    List<MongoChatRoomMembership> listMemberships(String memberId);

    void advanceLastReadSeq(String roomId, String memberId, Long lastMsgReadSeq);
}
