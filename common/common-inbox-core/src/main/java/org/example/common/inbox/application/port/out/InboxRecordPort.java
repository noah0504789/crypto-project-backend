package org.example.common.inbox.application.port.out;

public interface InboxRecordPort {
    void record(String consumerName, String eventId);
}
