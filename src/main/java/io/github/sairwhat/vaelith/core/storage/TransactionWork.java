package io.github.sairwhat.vaelith.core.storage;

@FunctionalInterface
public interface TransactionWork<T> {
    T execute(StorageTransaction transaction) throws Exception;
}
