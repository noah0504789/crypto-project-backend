package org.example.chat.chatroom.application.port.out

interface ChatRoomActivityProjectionMetricsPort {

    fun recordFlush(action: Runnable)

    fun recordClaimedRooms(rooms: Int)

    fun recordProjectedRoom(updatedMembers: Int, mismatchedMembers: Int)

    fun recordRebuiltRoom(members: Int)

    fun recordReclaimedRooms(rooms: Int)

    fun recordDiscardedRoom()

    fun recordFailedRoom()

    fun recordDirtyBacklog(dirtyRooms: Long)
}
