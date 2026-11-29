package io.github.sairwhat.vaelith.core.storage;

public final class StorageConfigurationException extends IllegalArgumentException {
    public StorageConfigurationException(String message) {
        super(message);
    }

    public StorageConfigurationException(String message, Throwable cause) {
        super(message, cause);
    }
}
