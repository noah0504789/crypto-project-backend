package org.example.common.outbox.adapter.out.mongo;

import org.bson.codecs.pojo.annotations.BsonId;

public record MongoOutboxSequence(@BsonId MongoOutbox.Stream stream, long sequence) {

    public static final String COLLECTION = "outbox_sequence";
}
