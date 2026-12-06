package org.example.common.dlq.adapter.out;

import org.example.common.dlq.exception.DlqPersistenceException;
import org.example.common.dlq.exception.TemporaryDlqPersistenceException;
import org.example.common.jpa.exception.TransientPersistenceFailures;

public final class DlqPersistenceExceptionTranslator {

    private DlqPersistenceExceptionTranslator() {
    }

    public static DlqPersistenceException translate(String message, Exception e) {
        if (TransientPersistenceFailures.isTransient(e)) {
            return new TemporaryDlqPersistenceException(message, e);
        }

        return new DlqPersistenceException(message, e);
    }
}
