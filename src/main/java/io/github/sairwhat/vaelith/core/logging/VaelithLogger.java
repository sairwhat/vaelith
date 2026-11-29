package io.github.sairwhat.vaelith.core.logging;

import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class VaelithLogger {
    private final Logger delegate;
    private final String component;

    public VaelithLogger(Logger delegate, String component) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.component = requireComponent(component);
    }

    public VaelithLogger child(String childComponent) {
        return new VaelithLogger(delegate, component + "/" + requireComponent(childComponent));
    }

    public void info(String message) {
        delegate.info(format(message));
    }

    public void warning(String message) {
        delegate.warning(format(message));
    }

    public void error(String message, Throwable failure) {
        delegate.log(Level.SEVERE, format(message), failure);
    }

    private String format(String message) {
        return "[" + component + "] " + Objects.requireNonNull(message, "message");
    }

    private static String requireComponent(String component) {
        Objects.requireNonNull(component, "component");
        if (component.isBlank()) {
            throw new IllegalArgumentException("component must not be blank");
        }
        return component;
    }
}
