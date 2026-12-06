package org.example.common.inbox.adapter.out;

import org.example.common.inbox.application.port.out.InboxRecordPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class JpaInboxRecordAdapter implements InboxRecordPort {

    private final InboxRepository repository;

    @Override
    @Transactional("transactionManager")
    public void record(String consumerName, String eventId) {
        repository.insertAndFlush(Inbox.of(consumerName, eventId));
    }
}
