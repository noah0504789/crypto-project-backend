package org.example.common.outbox.adapter.out;

import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface JpaOutboxRepository extends JpaRepository<JpaOutbox, String> {
    List<JpaOutbox> findByStatusOrderByCreatedAtAsc(OutboxStatus status, Pageable pageable);

    List<JpaOutbox> findByDispatchTypeAndStatusOrderByCreatedAtAscIdAsc(
            OutboxDispatchType dispatchType,
            OutboxStatus status,
            Pageable pageable
    );

    Optional<JpaOutbox> findFirstByDispatchTypeAndStatusAndAggregateTypeAndPartitionKeyOrderByCreatedAtAscIdAsc(
            OutboxDispatchType dispatchType,
            OutboxStatus status,
            String aggregateType,
            String partitionKey
    );
}
