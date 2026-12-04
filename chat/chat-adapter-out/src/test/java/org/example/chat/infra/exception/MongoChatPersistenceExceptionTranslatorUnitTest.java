package org.example.chat.infra.exception;

import com.mongodb.MongoException;
import com.mongodb.MongoExecutionTimeoutException;
import org.example.chat.chatmessage.domain.model.ChatMessage;
import org.example.chat.chatmessage.application.exception.ChatMessagePersistException;
import org.example.chat.exception.ChatPersistenceException;
import org.example.chat.chatmessage.application.exception.DuplicateChatMessageException;
import org.example.chat.exception.TemporaryChatPersistenceException;
import org.hibernate.exception.JDBCConnectionException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.data.mongodb.MongoTransactionException;
import org.springframework.data.mongodb.UncategorizedMongoDbException;

import java.sql.SQLTransientConnectionException;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class MongoChatPersistenceExceptionTranslatorUnitTest {

    private final String message = "failed to access mongo";

    @Nested
    @DisplayName("translate")
    class TranslateTest {

        @Test
        @DisplayName("TransientDataAccessException 계열이면 TemporaryChatPersistenceException으로 변환한다")
        void translateTransientDataAccessException() {
            // given
            TransientDataAccessResourceException exception =
                    new TransientDataAccessResourceException("temporary failure");

            // when
            ChatPersistenceException result =
                    MongoChatPersistenceExceptionTranslator.translate(message, exception);

            // then
            assertThat(result)
                    .isInstanceOf(TemporaryChatPersistenceException.class)
                    .hasMessage(message)
                    .hasCause(exception);
        }

        @Test
        @DisplayName("조회 시간 제한(maxTime) 초과가 cause에 있으면 TemporaryChatPersistenceException으로 변환한다")
        void translateMaxTimeExpired() {
            // given
            UncategorizedMongoDbException exception = new UncategorizedMongoDbException(
                    "operation exceeded time limit",
                    new MongoExecutionTimeoutException(50, "operation exceeded time limit")
            );

            // when
            ChatPersistenceException result =
                    MongoChatPersistenceExceptionTranslator.translate(message, exception);

            // then
            assertThat(result)
                    .isInstanceOf(TemporaryChatPersistenceException.class)
                    .hasCause(exception);
        }

        @Test
        @DisplayName("TransientTransactionError 라벨(트랜잭션 쓰기 충돌 등)이 원인에 있으면 TemporaryChatPersistenceException으로 변환한다")
        void translateTransientTransactionErrorLabel() {
            // given
            MongoException writeConflict = new MongoException(112, "WriteConflict");
            writeConflict.addLabel(MongoException.TRANSIENT_TRANSACTION_ERROR_LABEL);
            UncategorizedMongoDbException exception = new UncategorizedMongoDbException("write conflict", writeConflict);

            // when
            ChatPersistenceException result =
                    MongoChatPersistenceExceptionTranslator.translate(message, exception);

            // then
            assertThat(result)
                    .isInstanceOf(TemporaryChatPersistenceException.class)
                    .hasCause(exception);
        }

        @Test
        @DisplayName("MongoTransactionException이면 TemporaryChatPersistenceException으로 변환한다")
        void translateMongoTransactionException() {
            // given
            MongoTransactionException exception =
                    new MongoTransactionException("mongo transaction failure");

            // when
            ChatPersistenceException result =
                    MongoChatPersistenceExceptionTranslator.translate(message, exception);

            // then
            assertThat(result)
                    .isInstanceOf(TemporaryChatPersistenceException.class)
                    .hasMessage(message)
                    .hasCause(exception);
        }

        @Test
        @DisplayName("MongoTransactionException이 cause에 포함되어 있으면 TemporaryChatPersistenceException으로 변환한다")
        void translateMongoTransactionExceptionCause() {
            // given
            MongoTransactionException cause =
                    new MongoTransactionException("mongo transaction failure");

            RuntimeException exception = new RuntimeException(new IllegalStateException(cause));

            // when
            ChatPersistenceException result =
                    MongoChatPersistenceExceptionTranslator.translate(message, exception);

            // then
            assertThat(result)
                    .isInstanceOf(TemporaryChatPersistenceException.class)
                    .hasMessage(message)
                    .hasCause(exception);
        }

        @Test
        @DisplayName("SQLTransientConnectionException이 cause에 포함되어 있으면 TemporaryChatPersistenceException으로 변환한다")
        void translateSqlTransientConnectionExceptionCause() {
            // given
            SQLTransientConnectionException cause =
                    new SQLTransientConnectionException("connection failure");

            RuntimeException exception = new RuntimeException(cause);

            // when
            ChatPersistenceException result =
                    MongoChatPersistenceExceptionTranslator.translate(message, exception);

            // then
            assertThat(result)
                    .isInstanceOf(TemporaryChatPersistenceException.class)
                    .hasMessage(message)
                    .hasCause(exception);
        }

        @Test
        @DisplayName("JDBCConnectionException이 cause에 포함되어 있으면 TemporaryChatPersistenceException으로 변환한다")
        void translateJdbcConnectionExceptionCause() {
            // given
            JDBCConnectionException cause =
                    new JDBCConnectionException("jdbc connection failure", null);

            RuntimeException exception = new RuntimeException(cause);

            // when
            ChatPersistenceException result =
                    MongoChatPersistenceExceptionTranslator.translate(message, exception);

            // then
            assertThat(result)
                    .isInstanceOf(TemporaryChatPersistenceException.class)
                    .hasMessage(message)
                    .hasCause(exception);
        }

        @Test
        @DisplayName("Connection is not available 메시지가 포함되어 있으면 TemporaryChatPersistenceException으로 변환한다")
        void translateConnectionNotAvailableMessage() {
            // given
            RuntimeException exception =
                    new RuntimeException("Connection is not available, request timed out");

            // when
            ChatPersistenceException result =
                    MongoChatPersistenceExceptionTranslator.translate(message, exception);

            // then
            assertThat(result)
                    .isInstanceOf(TemporaryChatPersistenceException.class)
                    .hasMessage(message)
                    .hasCause(exception);
        }

        @Test
        @DisplayName("일시적 장애가 아니면 ChatPersistenceException으로 변환한다")
        void translateUnexpectedException() {
            // given
            RuntimeException exception =
                    new RuntimeException("unexpected mongo failure");

            // when
            ChatPersistenceException result =
                    MongoChatPersistenceExceptionTranslator.translate(message, exception);

            // then
            assertThat(result)
                    .isExactlyInstanceOf(ChatPersistenceException.class)
                    .hasMessage(message)
                    .hasCause(exception);
        }

        @Test
        @DisplayName("DuplicateKeyException이어도 일반 translate에서는 ChatPersistenceException으로 변환한다")
        void translateDuplicateKeyExceptionAsGeneralPersistenceException() {
            // given
            DuplicateKeyException exception =
                    new DuplicateKeyException("duplicate key");

            // when
            ChatPersistenceException result =
                    MongoChatPersistenceExceptionTranslator.translate(message, exception);

            // then
            assertThat(result)
                    .isExactlyInstanceOf(ChatPersistenceException.class)
                    .hasMessage(message)
                    .hasCause(exception);
        }
    }

    @Nested
    @DisplayName("translateChatMessageSave")
    class TranslateChatMessageSaveTest {

        @Test
        @DisplayName("DuplicateKeyException이면 DuplicateChatMessageException으로 변환한다")
        void translateDuplicateKeyException() {
            // given
            ChatMessage rollbackTarget = chatMessage();

            DuplicateKeyException exception =
                    new DuplicateKeyException("duplicate message");

            // when
            ChatPersistenceException result =
                    MongoChatPersistenceExceptionTranslator.translateChatMessageSave(
                            rollbackTarget,
                            message,
                            exception
                    );

            // then
            assertThat(result)
                    .isInstanceOf(DuplicateChatMessageException.class)
                    .hasMessage(message)
                    .hasCause(exception);
        }

        @Test
        @DisplayName("DuplicateKeyException이 cause에 포함되어 있으면 DuplicateChatMessageException으로 변환한다")
        void translateDuplicateKeyExceptionCause() {
            // given
            ChatMessage rollbackTarget = chatMessage();

            DuplicateKeyException cause =
                    new DuplicateKeyException("duplicate message");

            RuntimeException exception = new RuntimeException(cause);

            // when
            ChatPersistenceException result =
                    MongoChatPersistenceExceptionTranslator.translateChatMessageSave(
                            rollbackTarget,
                            message,
                            exception
                    );

            // then
            assertThat(result)
                    .isInstanceOf(DuplicateChatMessageException.class)
                    .hasMessage(message)
                    .hasCause(exception);
        }

        @Test
        @DisplayName("일시적 장애이면 TemporaryChatPersistenceException으로 변환한다")
        void translateTemporaryFailure() {
            // given
            ChatMessage rollbackTarget = chatMessage();

            TransientDataAccessResourceException exception =
                    new TransientDataAccessResourceException("temporary mongo failure");

            // when
            ChatPersistenceException result =
                    MongoChatPersistenceExceptionTranslator.translateChatMessageSave(
                            rollbackTarget,
                            message,
                            exception
                    );

            // then
            assertThat(result)
                    .isInstanceOf(TemporaryChatPersistenceException.class)
                    .hasMessage(message)
                    .hasCause(exception);
        }

        @Test
        @DisplayName("일반 저장 실패이면 ChatMessagePersistException으로 변환한다")
        void translateUnexpectedSaveFailure() {
            // given
            ChatMessage rollbackTarget = chatMessage();

            RuntimeException exception =
                    new RuntimeException("unexpected save failure");

            // when
            ChatPersistenceException result =
                    MongoChatPersistenceExceptionTranslator.translateChatMessageSave(
                            rollbackTarget,
                            message,
                            exception
                    );

            // then
            assertThat(result)
                    .isInstanceOf(ChatMessagePersistException.class)
                    .hasMessage(message)
                    .hasCause(exception);
        }

        @Test
        @DisplayName("DuplicateKeyException과 일시적 장애가 함께 있으면 DuplicateChatMessageException을 우선한다")
        void translateDuplicateKeyBeforeTemporaryFailure() {
            // given
            ChatMessage rollbackTarget = chatMessage();

            TransientDataAccessResourceException temporaryCause =
                    new TransientDataAccessResourceException("temporary failure");

            DuplicateKeyException exception =
                    new DuplicateKeyException("duplicate message", temporaryCause);

            // when
            ChatPersistenceException result =
                    MongoChatPersistenceExceptionTranslator.translateChatMessageSave(
                            rollbackTarget,
                            message,
                            exception
                    );

            // then
            assertThat(result)
                    .isInstanceOf(DuplicateChatMessageException.class)
                    .hasMessage(message)
                    .hasCause(exception);
        }
    }

    private ChatMessage chatMessage() {
        return ChatMessage.create(
                "100000000000000000000001",
                "000000000000000000000001",
                "writer-1",
                "hello",
                LocalDateTime.of(2026, 1, 1, 10, 0)
        );
    }
}
