package org.example.common.outbox.adapter.out;

import org.example.common.jpa.exception.TransientPersistenceFailures;
import org.example.common.outbox.exception.OutboxPersistenceException;
import org.example.common.outbox.exception.TemporaryOutboxPersistenceException;

public final class OutboxPersistenceExceptionTranslator {

    private OutboxPersistenceExceptionTranslator() {
    }

    public static OutboxPersistenceException translate(String message, Exception e) {
        if (TransientPersistenceFailures.isTransient(e)) {
            return new TemporaryOutboxPersistenceException(message, e);
        }

        return new OutboxPersistenceException(message, e);
    }
}
