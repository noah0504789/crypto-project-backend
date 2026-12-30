package org.example.common.outbox.adapter.out;

import org.example.common.outbox.domain.OutboxDispatchType;
import org.example.common.outbox.domain.OutboxStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface JpaOutboxRepository extends JpaRepository<JpaOutbox, String> {
    List<JpaOutbox> findByStatusOrderByCreatedAtAsc(OutboxStatus status, Pageable pageable);

    @Query("""
            select o from JpaOutbox o
            where o.dispatchType = :dispatchType and o.status = :status
              and (o.retryCnt = 0 or o.updatedAt <= :retryCutoff)
            order by o.createdAt, o.id
            """)
    List<JpaOutbox> findReady(
            @Param("dispatchType") OutboxDispatchType dispatchType,
            @Param("status") OutboxStatus status,
            @Param("retryCutoff") LocalDateTime retryCutoff,
            Pageable pageable
    );
}
