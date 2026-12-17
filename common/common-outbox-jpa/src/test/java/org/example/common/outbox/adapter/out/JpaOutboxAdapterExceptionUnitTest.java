package org.example.common.outbox.adapter.out;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.example.common.outbox.exception.OutboxPersistenceException;
import org.example.common.outbox.exception.TemporaryOutboxPersistenceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.dao.TransientDataAccessResourceException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

class JpaOutboxAdapterExceptionUnitTest {

    private JpaOutboxRepository repository;
    private AbstractOutboxEventList eventList;
    private JpaOutboxAdapter sut;

    @BeforeEach
    void setUp() {
        repository = mock(JpaOutboxRepository.class);
        eventList = mock(AbstractOutboxEventList.class);
        given(eventList.getTxId()).willReturn("tx-1");
        given(eventList.getEventList()).willReturn(List.of());
        sut = new JpaOutboxAdapter(repository, new ObjectMapper());
    }

    @Test
    @DisplayName("일시적이지 않은 DataAccessException 은 OutboxPersistenceException 로 감싼다")
    void wrapsDataAccessException() {
        DataRetrievalFailureException failure = new DataRetrievalFailureException("save failed");
        doThrow(failure).when(repository).saveAll(anyList());

        assertThatThrownBy(() -> sut.saveAll(eventList))
                .isExactlyInstanceOf(OutboxPersistenceException.class)
                .hasCause(failure);
    }

    @Test
    @DisplayName("일시적 DataAccessException 은 TemporaryOutboxPersistenceException 로 감싼다")
    void wrapsTransientDataAccessException() {
        TransientDataAccessResourceException failure = new TransientDataAccessResourceException("temporary");
        doThrow(failure).when(repository).saveAll(anyList());

        assertThatThrownBy(() -> sut.saveAll(eventList))
                .isInstanceOf(TemporaryOutboxPersistenceException.class)
                .hasCause(failure);
    }

    @Test
    @DisplayName("예상하지 못한 예외는 OutboxPersistenceException 로 감싼다")
    void wrapsUnexpectedException() {
        RuntimeException failure = new RuntimeException("unexpected");
        doThrow(failure).when(repository).saveAll(anyList());

        assertThatThrownBy(() -> sut.saveAll(eventList))
                .isInstanceOf(OutboxPersistenceException.class)
                .hasCause(failure);
    }
}
