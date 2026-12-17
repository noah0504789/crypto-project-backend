package org.example.common.dlq.adapter.out;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.common.dlq.domain.event.AbstractDlqEventList;
import org.example.common.dlq.exception.DlqPersistenceException;
import org.example.common.dlq.exception.TemporaryDlqPersistenceException;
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

class JpaDlqAdapterExceptionUnitTest {

    private JpaDlqRepository repository;
    private AbstractDlqEventList eventList;
    private JpaDlqAdapter sut;

    @BeforeEach
    void setUp() {
        repository = mock(JpaDlqRepository.class);
        eventList = mock(AbstractDlqEventList.class);
        given(eventList.getTxId()).willReturn("tx-1");
        given(eventList.getEventList()).willReturn(List.of());
        sut = new JpaDlqAdapter(repository, new ObjectMapper());
    }

    @Test
    @DisplayName("일시적이지 않은 DataAccessException 은 DlqPersistenceException 로 감싼다")
    void wrapsDataAccessException() {
        DataRetrievalFailureException failure = new DataRetrievalFailureException("save failed");
        doThrow(failure).when(repository).saveAll(anyList());

        assertThatThrownBy(() -> sut.saveAll(eventList))
                .isExactlyInstanceOf(DlqPersistenceException.class)
                .hasCause(failure);
    }

    @Test
    @DisplayName("일시적 DataAccessException 은 TemporaryDlqPersistenceException 로 감싼다")
    void wrapsTransientDataAccessException() {
        TransientDataAccessResourceException failure = new TransientDataAccessResourceException("temporary");
        doThrow(failure).when(repository).saveAll(anyList());

        assertThatThrownBy(() -> sut.saveAll(eventList))
                .isInstanceOf(TemporaryDlqPersistenceException.class)
                .hasCause(failure);
    }

    @Test
    @DisplayName("예상하지 못한 예외는 DlqPersistenceException 로 감싼다")
    void wrapsUnexpectedException() {
        RuntimeException failure = new RuntimeException("unexpected");
        doThrow(failure).when(repository).saveAll(anyList());

        assertThatThrownBy(() -> sut.saveAll(eventList))
                .isInstanceOf(DlqPersistenceException.class)
                .hasCause(failure);
    }
}
