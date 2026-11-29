package io.github.sairwhat.vaelith.core.service;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class ServiceRegistry {
    private final Object lock = new Object();
    private final Map<Class<?>, Entry<?>> services = new HashMap<>();

    public <T> ServiceRegistration register(Class<T> serviceType, T service) {
        Objects.requireNonNull(serviceType, "serviceType");
        Objects.requireNonNull(service, "service");
        if (!serviceType.isInstance(service)) {
            throw new IllegalArgumentException(service.getClass().getName()
                    + " is not an instance of " + serviceType.getName());
        }

        Object token = new Object();
        synchronized (lock) {
            if (services.containsKey(serviceType)) {
                throw new IllegalStateException("Service is already registered: " + serviceType.getName());
            }
            services.put(serviceType, new Entry<>(service, token));
        }
        return () -> {
            synchronized (lock) {
                Entry<?> current = services.get(serviceType);
                if (current != null && current.token() == token) {
                    services.remove(serviceType);
                }
            }
        };
    }

    public <T> Optional<T> find(Class<T> serviceType) {
        Objects.requireNonNull(serviceType, "serviceType");
        synchronized (lock) {
            Entry<?> entry = services.get(serviceType);
            return entry == null ? Optional.empty() : Optional.of(serviceType.cast(entry.service()));
        }
    }

    public <T> T require(Class<T> serviceType) {
        return find(serviceType).orElseThrow(
                () -> new IllegalStateException("Required service is not registered: " + serviceType.getName())
        );
    }

    private record Entry<T>(T service, Object token) {
    }

    @FunctionalInterface
    public interface ServiceRegistration extends AutoCloseable {
        @Override
        void close();
    }
}
