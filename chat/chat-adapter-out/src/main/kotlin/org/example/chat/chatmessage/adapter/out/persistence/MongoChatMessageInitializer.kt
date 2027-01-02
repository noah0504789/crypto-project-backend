package org.example.chat.chatmessage.adapter.out.persistence

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.ApplicationListener
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.stereotype.Component

@Component
class MongoChatMessageInitializer(
    @Qualifier("primaryMongoTemplate") private val chatMongoTemplate: MongoTemplate,
) : ApplicationListener<ApplicationReadyEvent> {

    override fun onApplicationEvent(event: ApplicationReadyEvent) {
        if (!chatMongoTemplate.collectionExists(MongoChatMessage::class.java)) {
            chatMongoTemplate.createCollection(MongoChatMessage::class.java)
        }
    }
}
