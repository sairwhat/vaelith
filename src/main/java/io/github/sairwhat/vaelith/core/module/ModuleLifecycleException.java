package io.github.sairwhat.vaelith.core.module;

public final class ModuleLifecycleException extends RuntimeException {
    public ModuleLifecycleException(String message) {
        super(message);
    }

    public ModuleLifecycleException(String message, Throwable cause) {
        super(message, cause);
    }
}
