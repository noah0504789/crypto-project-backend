package org.example.common.outbox.util;

import org.example.common.outbox.application.port.out.EventPublisherPort;
import org.example.common.outbox.application.port.out.OutboxMessage;

import java.util.Collection;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

public final class OrderedOutboxPublishHelper {

    private OrderedOutboxPublishHelper() {
    }

    // Only the polling thread touches storage. A key advances after its current ACK is recorded.
    public static <K, R> void publish(EventPublisherPort publisher, Collection<K> keys, int limit,
                                      Function<K, R> claim, Function<R, OutboxMessage> message,
                                      Predicate<R> markPublished, BiConsumer<R, Throwable> recordFailure) {
        BlockingQueue<Result<K, R>> completed = new LinkedBlockingQueue<>();
        int submitted = 0;
        for (K key : keys) {
            if (submitted == limit) break;
            if (submit(publisher, key, claim.apply(key), message, completed)) submitted++;
        }

        for (int received = 0; received < submitted; received++) {
            Result<K, R> result = await(completed);
            if (result.failure() != null) {
                recordFailure.accept(result.row(), result.failure());
            } else if (markPublished.test(result.row()) && submitted < limit
                    && submit(publisher, result.key(), claim.apply(result.key()), message, completed)) {
                submitted++;
            }
        }
    }

    private static <K, R> boolean submit(EventPublisherPort publisher, K key, R row,
                                         Function<R, OutboxMessage> message, BlockingQueue<Result<K, R>> results) {
        if (row == null) return false;
        try {
            publisher.publish(message.apply(row))
                    .whenComplete((ignored, error) -> results.add(new Result<>(key, row, error)));
        } catch (RuntimeException error) {
            results.add(new Result<>(key, row, error));
        }
        return true;
    }

    private static <K, R> Result<K, R> await(BlockingQueue<Result<K, R>> results) {
        try {
            return results.take();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Outbox publishing interrupted", e);
        }
    }

    private record Result<K, R>(K key, R row, Throwable failure) {
    }
}
