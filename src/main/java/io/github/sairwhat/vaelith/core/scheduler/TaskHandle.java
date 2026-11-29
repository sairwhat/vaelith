package io.github.sairwhat.vaelith.core.scheduler;

public interface TaskHandle {
    /** Cancels queued work; returns false once the callback has started or finished. */
    boolean cancel();

    /** True only when cancellation succeeded before callback execution began. */
    boolean isCancelled();

    /** True after cancellation, retirement, or callback completion. */
    boolean isDone();
}
