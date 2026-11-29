package io.github.sairwhat.vaelith.core.storage;

public final class StorageClosedException extends StorageException {
    public StorageClosedException() {
        super("Storage is closing or closed");
    }
}
