package io.github.sairwhat.vaelith.core.storage;

import java.util.concurrent.CompletionStage;

public interface StorageService extends AutoCloseable {
    CompletionStage<Void> ready();

    CompletionStage<Void> shutdownComplete();

    <T> CompletionStage<T> transaction(StorageScope scope, TransactionWork<T> work);

    StorageState state();

    int queuedTransactions();

    @Override
    void close();
}
