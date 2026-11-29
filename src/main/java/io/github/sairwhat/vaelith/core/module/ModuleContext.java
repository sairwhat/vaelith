package io.github.sairwhat.vaelith.core.module;

import io.github.sairwhat.vaelith.core.logging.VaelithLogger;
import io.github.sairwhat.vaelith.core.service.ServiceRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class ModuleContext {
    private final String moduleId;
    private final ServiceRegistry services;
    private final VaelithLogger logger;
    private final List<ServiceRegistry.ServiceRegistration> registrations = new ArrayList<>();
    private boolean closed;

    ModuleContext(String moduleId, ServiceRegistry services, VaelithLogger logger) {
        this.moduleId = Objects.requireNonNull(moduleId, "moduleId");
        this.services = Objects.requireNonNull(services, "services");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    public String moduleId() {
        return moduleId;
    }

    public VaelithLogger logger() {
        return logger;
    }

    public synchronized <T> void registerService(Class<T> serviceType, T service) {
        if (closed) {
            throw new IllegalStateException("Module context is closed: " + moduleId);
        }
        registrations.add(services.register(serviceType, service));
    }

    public <T> Optional<T> findService(Class<T> serviceType) {
        return services.find(serviceType);
    }

    public <T> T requireService(Class<T> serviceType) {
        return services.require(serviceType);
    }

    synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        for (int index = registrations.size() - 1; index >= 0; index--) {
            registrations.get(index).close();
        }
        registrations.clear();
    }
}
