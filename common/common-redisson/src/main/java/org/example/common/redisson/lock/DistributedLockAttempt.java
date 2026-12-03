package org.example.common.redisson.lock;

public record DistributedLockAttempt<T>(Outcome outcome, T value) {

    public enum Outcome {
        ACQUIRED,
        CONTENDED,
        ERROR
    }

    public static <T> DistributedLockAttempt<T> acquired(T value) {
        return new DistributedLockAttempt<>(Outcome.ACQUIRED, value);
    }

    public static <T> DistributedLockAttempt<T> contended() {
        return new DistributedLockAttempt<>(Outcome.CONTENDED, null);
    }

    public static <T> DistributedLockAttempt<T> error() {
        return new DistributedLockAttempt<>(Outcome.ERROR, null);
    }

    public boolean isAcquired() {
        return outcome == Outcome.ACQUIRED;
    }
}
