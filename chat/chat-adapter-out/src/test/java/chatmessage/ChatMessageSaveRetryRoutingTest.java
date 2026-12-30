package chatmessage;

import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.example.chat.chatmessage.application.port.in.ChatMessageCommandUseCase;
import org.example.chat.chatmessage.application.port.out.ChatMessageCachePort;
import org.example.chat.chatmessage.application.port.out.ChatMessagePersistencePort;
import org.example.chat.chatmessage.application.service.ChatMessageCommandService;
import org.example.chat.chatmessage.application.service.command.ChatMessageSaveCommand;
import org.example.chat.chatroom.application.port.out.ChatRoomPersistencePort;
import org.example.chat.chatroom.domain.model.ChatRoom;
import org.example.chat.chatroom.domain.model.ChatRoomCategory;
import org.example.common.outbox.application.port.out.OutboxEventListPublishPort;
import org.example.common.outbox.domain.event.AbstractOutboxEventList;
import org.example.common.outbox.exception.TemporaryOutboxPersistenceException;
import org.example.common.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.annotation.EnableRetry;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.TransactionSystemException;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;

/** 실제 재시도·트랜잭션 프록시로 메시지 저장의 재시도 대상과 소진 동작을 확인한다. 직접 호출하는 단위 테스트로는 검증되지 않는다. */
@SpringJUnitConfig(ChatMessageSaveRetryRoutingTest.Config.class)
@TestPropertySource(properties = {
        "chat.retry.max-attempts=2",
        "chat.retry.backoff-delay-ms=1",
        "chat.retry.backoff-multiplier=2"
})
class ChatMessageSaveRetryRoutingTest {

    private static final String ROOM_ID = "000000000000000000000001";
    private static final String WRITER_ID = "writer-1";

    @Autowired
    private ChatMessageCommandUseCase messageCommands;

    @Autowired
    private ChatRoomPersistencePort rooms;

    @Autowired
    private OutboxEventListPublishPort outbox;

    @Autowired
    private PlatformTransactionManager chatMongoTransactionManager;

    @BeforeEach
    void setUp() {
        reset(rooms, outbox, chatMongoTransactionManager);
        given(chatMongoTransactionManager.getTransaction(any())).willAnswer(invocation -> new SimpleTransactionStatus());
        given(rooms.findById(ROOM_ID)).willReturn(Optional.of(ChatRoom.create(
                ROOM_ID, WRITER_ID, "title", "description", ChatRoomCategory.values()[0],
                LocalDateTime.of(2026, 1, 1, 10, 0))));
    }

    @Test
    @DisplayName("Outbox 일시 장애는 재시도되어 성공한다(random backoff 설정이 프록시에서 동작)")
    void temporaryOutboxFailureIsRetried() {
        willThrow(new TemporaryOutboxPersistenceException("sequence conflict", new RuntimeException()))
                .willDoNothing()
                .given(outbox).publish(any(AbstractOutboxEventList.class));

        assertThatCode(() -> messageCommands.save(command())).doesNotThrowAnyException();

        then(outbox).should(times(2)).publish(any(AbstractOutboxEventList.class));
    }

    @Test
    @DisplayName("트랜잭션 커밋 실패도 재시도되어 새 트랜잭션으로 성공한다(재시도가 트랜잭션 바깥)")
    void commitFailureIsRetriedInNewTransaction() {
        willThrow(new TransactionSystemException("commit failed: write conflict"))
                .willDoNothing()
                .given(chatMongoTransactionManager).commit(any());

        assertThatCode(() -> messageCommands.save(command())).doesNotThrowAnyException();

        then(chatMongoTransactionManager).should(times(2)).getTransaction(any());
        then(chatMongoTransactionManager).should(times(2)).commit(any());
        then(outbox).should(times(2)).publish(any(AbstractOutboxEventList.class));
    }

    @Test
    @DisplayName("재시도가 소진되면 원래 예외를 그대로 올린다")
    void exhaustedRetryRethrowsOriginal() {
        TemporaryOutboxPersistenceException failure =
                new TemporaryOutboxPersistenceException("sequence conflict", new RuntimeException());
        willThrow(failure).given(outbox).publish(any(AbstractOutboxEventList.class));

        assertThatThrownBy(() -> messageCommands.save(command())).isSameAs(failure);

        then(outbox).should(times(2)).publish(any(AbstractOutboxEventList.class));
    }

    private static ChatMessageSaveCommand command() {
        return new ChatMessageSaveCommand("100000000000000000000001", ROOM_ID, WRITER_ID, "hello", "client-1");
    }

    @Configuration
    @EnableRetry
    @EnableTransactionManagement
    static class Config {

        @Bean("chatMongoTransactionManager")
        PlatformTransactionManager chatMongoTransactionManager() {
            return mock(PlatformTransactionManager.class);
        }

        @Bean
        ChatRoomPersistencePort rooms() {
            return mock(ChatRoomPersistencePort.class);
        }

        @Bean
        OutboxEventListPublishPort outbox() {
            return mock(OutboxEventListPublishPort.class);
        }

        @Bean
        ChatMessageCommandService chatMessageCommandService(ChatRoomPersistencePort rooms, OutboxEventListPublishPort outbox) {
            Clock clock = mock(Clock.class);
            given(clock.nowLocalDateTime()).willReturn(LocalDateTime.of(2026, 1, 1, 10, 1));
            return new ChatMessageCommandService(
                    mock(ChatMessagePersistencePort.class), mock(ChatMessageCachePort.class), rooms, outbox, clock,
                    new TransactionTemplate(mock(PlatformTransactionManager.class)));
        }
    }
}
