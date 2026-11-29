package io.github.sairwhat.vaelith.core.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServiceRegistryTest {
    @Test
    void registersAndRetrievesServicesByTheirDeclaredType() {
        ServiceRegistry registry = new ServiceRegistry();
        ExampleService service = new ExampleService();

        ServiceRegistry.ServiceRegistration registration = registry.register(ExampleService.class, service);

        assertTrue(registry.find(ExampleService.class).isPresent());
        assertEquals(service, registry.require(ExampleService.class));
        registration.close();
        assertFalse(registry.find(ExampleService.class).isPresent());
    }

    @Test
    void rejectsDuplicateOrIllTypedRegistrationsAndMissingRequiredServices() {
        ServiceRegistry registry = new ServiceRegistry();
        registry.register(ExampleService.class, new ExampleService());

        assertThrows(IllegalStateException.class,
                () -> registry.register(ExampleService.class, new ExampleService()));
        assertThrows(IllegalArgumentException.class, () -> registerWrongType(registry));
        IllegalStateException missing = assertThrows(
                IllegalStateException.class, () -> registry.require(OtherService.class)
        );
        assertTrue(missing.getMessage().contains("OtherService"));
    }

    @Test
    void oldRegistrationCannotRemoveAReplacement() {
        ServiceRegistry registry = new ServiceRegistry();
        ServiceRegistry.ServiceRegistration old = registry.register(ExampleService.class, new ExampleService());
        old.close();
        ExampleService replacement = new ExampleService();
        registry.register(ExampleService.class, replacement);

        old.close();

        assertEquals(replacement, registry.require(ExampleService.class));
    }

    private static final class ExampleService {
    }

    private static final class OtherService {
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void registerWrongType(ServiceRegistry registry) {
        registry.register((Class) ExampleService.class, new OtherService());
    }
}
