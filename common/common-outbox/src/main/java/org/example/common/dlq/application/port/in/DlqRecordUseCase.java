package org.example.common.dlq.application.port.in;

public interface DlqRecordUseCase {

    void complete(String id);

    void fail(String id, String errorMessage);
}
