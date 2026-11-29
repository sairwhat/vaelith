package io.github.sairwhat.vaelith.core.module;

import java.util.Set;

/**
 * A required unit of core runtime lifecycle. Dependencies name other registered modules
 * and are resolved before any lifecycle callback runs.
 *
 * <p>Lifecycle callbacks are synchronous. They must not perform blocking I/O or wait for
 * scheduler tasks; move blocking work to an asynchronous service and keep callbacks short.</p>
 */
public interface VaelithModule {
    String id();

    Set<String> dependencies();

    void onEnable(ModuleContext context) throws Exception;

    void onDisable(ModuleContext context) throws Exception;
}
