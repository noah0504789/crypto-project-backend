package org.example.notification.adapter.out.persistence

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.ApplicationListener
import org.springframework.data.mongodb.core.MongoTemplate
import org.springframework.stereotype.Component

@Component
class MongoNotificationInitializer(
    @Qualifier("primaryMongoTemplate") private val primaryMongoTemplate: MongoTemplate,
) : ApplicationListener<ApplicationReadyEvent> {

    override fun onApplicationEvent(event: ApplicationReadyEvent) {
        createIfMissing(MongoNotification::class.java)
        createIfMissing(MongoNotificationRecipient::class.java)
    }

    private fun createIfMissing(type: Class<*>) {
        if (!primaryMongoTemplate.collectionExists(type)) {
            primaryMongoTemplate.createCollection(type)
        }
    }
}
