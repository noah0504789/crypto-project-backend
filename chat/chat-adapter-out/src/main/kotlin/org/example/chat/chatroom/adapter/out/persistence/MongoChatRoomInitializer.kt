package org.example.chat.chatroom.adapter.out.persistence

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.ApplicationListener
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.stereotype.Component

@Component
class MongoChatRoomInitializer(
    @Qualifier("primaryMongoTemplate") private val chatMongoTemplate: MongoTemplate,
) : ApplicationListener<ApplicationReadyEvent> {

    override fun onApplicationEvent(event: ApplicationReadyEvent) {
        listOf(MongoChatRoom::class.java, MongoChatRoomMembership::class.java)
            .filterNot { chatMongoTemplate.collectionExists(it) }
            .forEach { chatMongoTemplate.createCollection(it) }
    }
}
