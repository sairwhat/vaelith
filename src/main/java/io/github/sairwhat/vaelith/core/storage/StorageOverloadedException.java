package io.github.sairwhat.vaelith.core.storage;

public final class StorageOverloadedException extends StorageException {
    public StorageOverloadedException() {
        super("The bounded storage transaction queue is full");
    }
}
