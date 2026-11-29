package io.github.sairwhat.vaelith.core.module;

import io.github.sairwhat.vaelith.core.logging.VaelithLogger;
import io.github.sairwhat.vaelith.core.service.ServiceRegistry;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModuleManagerTest {
    @Test
    void initializesDependenciesFirstAndDisablesInReverseOrder() {
        List<String> events = new ArrayList<>();
        ModuleManager manager = manager();
        manager.register(module("feature", Set.of("core"), events));
        manager.register(module("core", Set.of(), events));

        manager.start();
        manager.close();

        assertEquals(List.of("enable:core", "enable:feature", "disable:feature", "disable:core"), events);
        assertEquals(ModuleManager.ModuleState.DISABLED, manager.moduleStates().get("feature"));
    }

    @Test
    void dependencyServicesRemainAvailableUntilTheDependentModuleDisables() {
        ServiceRegistry services = new ServiceRegistry();
        List<String> events = new ArrayList<>();
        ModuleManager manager = new ModuleManager(services, logger());
        manager.register(new VaelithModule() {
            @Override
            public String id() {
                return "core";
            }

            @Override
            public Set<String> dependencies() {
                return Set.of();
            }

            @Override
            public void onEnable(ModuleContext context) {
                context.registerService(BaseService.class, new BaseService());
                events.add("enable:core");
            }

            @Override
            public void onDisable(ModuleContext context) {
                events.add("disable:core");
            }
        });
        manager.register(new VaelithModule() {
            @Override
            public String id() {
                return "feature";
            }

            @Override
            public Set<String> dependencies() {
                return Set.of("core");
            }

            @Override
            public void onEnable(ModuleContext context) {
                assertNotNull(context.requireService(BaseService.class));
                events.add("enable:feature");
            }

            @Override
            public void onDisable(ModuleContext context) {
                assertNotNull(context.requireService(BaseService.class));
                events.add("disable:feature");
            }
        });

        manager.start();
        manager.close();

        assertEquals(List.of("enable:core", "enable:feature", "disable:feature", "disable:core"), events);
        assertTrue(services.find(BaseService.class).isEmpty());
    }

    @Test
    void detectsMissingDependenciesBeforeAnyModuleStarts() {
        List<String> events = new ArrayList<>();
        ModuleManager manager = manager();
        manager.register(module("feature", Set.of("missing"), events));

        ModuleLifecycleException failure = assertThrows(ModuleLifecycleException.class, manager::start);

        assertTrue(failure.getMessage().contains("missing module 'missing'"));
        assertTrue(events.isEmpty());
    }

    @Test
    void detectsCircularDependenciesBeforeAnyModuleStarts() {
        List<String> events = new ArrayList<>();
        ModuleManager manager = manager();
        manager.register(module("alpha", Set.of("beta"), events));
        manager.register(module("beta", Set.of("alpha"), events));

        ModuleLifecycleException failure = assertThrows(ModuleLifecycleException.class, manager::start);

        assertTrue(failure.getMessage().contains("alpha -> beta -> alpha"));
        assertTrue(events.isEmpty());
    }

    @Test
    void failedInitializationRollsBackTheFailingAndPreviouslyEnabledModulesAndTheirServices() {
        ServiceRegistry services = new ServiceRegistry();
        List<String> events = new ArrayList<>();
        ModuleManager manager = new ModuleManager(services, logger());
        manager.register(new RecordingModule("base", Set.of(), events, null, true));
        manager.register(new RecordingModule("broken", Set.of("base"), events,
                new IllegalStateException("initialization failed"), false));

        ModuleLifecycleException failure = assertThrows(ModuleLifecycleException.class, manager::start);

        assertEquals(List.of("enable:base", "enable:broken", "disable:broken", "disable:base"), events);
        assertEquals(1, failure.getSuppressed().length);
        assertTrue(services.find(BaseService.class).isEmpty());
        assertTrue(services.find(BrokenService.class).isEmpty());
        assertEquals(ModuleManager.ModuleState.FAILED, manager.moduleStates().get("broken"));
        assertEquals(ModuleManager.ModuleState.DISABLED, manager.moduleStates().get("base"));
    }

    @Test
    void shutdownContinuesAfterLifecycleFailureAndReleasesServices() {
        ServiceRegistry services = new ServiceRegistry();
        List<String> events = new ArrayList<>();
        ModuleManager manager = new ModuleManager(services, logger());
        manager.register(new RecordingModule("base", Set.of(), events, null, true));
        manager.register(new RecordingModule("broken-stop", Set.of("base"), events, null, false));

        manager.start();
        ModuleLifecycleException failure = assertThrows(ModuleLifecycleException.class, manager::close);

        assertEquals(1, failure.getSuppressed().length);
        assertEquals(List.of("enable:base", "enable:broken-stop", "disable:broken-stop", "disable:base"), events);
        assertFalse(services.find(BaseService.class).isPresent());
        assertFalse(services.find(BrokenService.class).isPresent());
        assertEquals(ModuleManager.ModuleState.DISABLED, manager.moduleStates().get("base"));
        assertEquals(ModuleManager.ModuleState.FAILED, manager.moduleStates().get("broken-stop"));
    }

    private static ModuleManager manager() {
        return new ModuleManager(new ServiceRegistry(), logger());
    }

    private static VaelithLogger logger() {
        return new VaelithLogger(Logger.getLogger("ModuleManagerTest"), "Test");
    }

    private static VaelithModule module(String id, Set<String> dependencies, List<String> events) {
        return new VaelithModule() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public Set<String> dependencies() {
                return dependencies;
            }

            @Override
            public void onEnable(ModuleContext context) {
                events.add("enable:" + id);
            }

            @Override
            public void onDisable(ModuleContext context) {
                events.add("disable:" + id);
            }
        };
    }

    private static final class RecordingModule implements VaelithModule {
        private final String id;
        private final Set<String> dependencies;
        private final List<String> events;
        private final RuntimeException enableFailure;
        private final boolean disableSuccessfully;

        private RecordingModule(
                String id,
                Set<String> dependencies,
                List<String> events,
                RuntimeException enableFailure,
                boolean disableSuccessfully
        ) {
            this.id = id;
            this.dependencies = dependencies;
            this.events = events;
            this.enableFailure = enableFailure;
            this.disableSuccessfully = disableSuccessfully;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public Set<String> dependencies() {
            return dependencies;
        }

        @Override
        public void onEnable(ModuleContext context) {
            events.add("enable:" + id);
            if (id.equals("base")) {
                context.registerService(BaseService.class, new BaseService());
            } else {
                context.registerService(BrokenService.class, new BrokenService());
            }
            if (enableFailure != null) {
                throw enableFailure;
            }
        }

        @Override
        public void onDisable(ModuleContext context) {
            events.add("disable:" + id);
            if (!disableSuccessfully) {
                throw new IllegalStateException("shutdown failed");
            }
        }
    }

    private static final class BaseService {
    }

    private static final class BrokenService {
    }
}
