package io.github.sairwhat.vaelith.core.module;

import io.github.sairwhat.vaelith.core.logging.VaelithLogger;
import io.github.sairwhat.vaelith.core.service.ServiceRegistry;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

public final class ModuleManager implements AutoCloseable {
    private static final Pattern MODULE_ID = Pattern.compile("[a-z][a-z0-9-]{0,63}");

    private final Map<String, RegisteredModule> modules = new LinkedHashMap<>();
    private final List<RegisteredModule> activeModules = new ArrayList<>();
    private final ServiceRegistry services;
    private final VaelithLogger logger;
    private ManagerState state = ManagerState.NEW;

    public ModuleManager(ServiceRegistry services, VaelithLogger logger) {
        this.services = Objects.requireNonNull(services, "services");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    public synchronized void register(VaelithModule module) {
        Objects.requireNonNull(module, "module");
        if (state != ManagerState.NEW) {
            throw new IllegalStateException("Modules may only be registered before startup");
        }
        String id = Objects.requireNonNull(module.id(), "module.id()");
        if (!MODULE_ID.matcher(id).matches()) {
            throw new IllegalArgumentException("Invalid module id: " + id);
        }
        Set<String> dependencies = Set.copyOf(Objects.requireNonNull(
                module.dependencies(), "module.dependencies()"
        ));
        if (modules.putIfAbsent(id, new RegisteredModule(id, module, dependencies)) != null) {
            throw new IllegalArgumentException("Duplicate module id: " + id);
        }
    }

    public synchronized void start() {
        if (state != ManagerState.NEW) {
            throw new IllegalStateException("Module manager can only start once; current state: " + state);
        }
        state = ManagerState.STARTING;

        List<String> order;
        try {
            order = resolveOrder();
        } catch (RuntimeException failure) {
            state = ManagerState.FAILED;
            throw failure;
        }

        for (String id : order) {
            RegisteredModule registered = modules.get(id);
            ModuleContext context = new ModuleContext(id, services, logger.child(id));
            registered.context = context;
            registered.state = ModuleState.ENABLING;
            activeModules.add(registered);
            try {
                registered.module.onEnable(context);
                registered.state = ModuleState.ENABLED;
                logger.info("Enabled module '" + id + "'.");
            } catch (Exception failure) {
                registered.state = ModuleState.FAILED;
                ModuleLifecycleException startupFailure =
                        new ModuleLifecycleException("Failed to enable module '" + id + "'", failure);
                logger.error("Module '" + id + "' failed to enable; rolling back startup.", failure);
                rollback(startupFailure, id);
                state = ManagerState.FAILED;
                throw startupFailure;
            }
        }
        state = ManagerState.STARTED;
    }

    public synchronized Map<String, ModuleState> moduleStates() {
        Map<String, ModuleState> snapshot = new LinkedHashMap<>();
        modules.forEach((id, registered) -> snapshot.put(id, registered.state));
        return Collections.unmodifiableMap(snapshot);
    }

    @Override
    public synchronized void close() {
        if (state == ManagerState.STOPPED) {
            return;
        }
        if (state == ManagerState.STOPPING) {
            return;
        }
        state = ManagerState.STOPPING;
        ModuleLifecycleException shutdownFailure = stopActive(null, null);
        state = ManagerState.STOPPED;
        if (shutdownFailure != null) {
            throw shutdownFailure;
        }
    }

    private List<String> resolveOrder() {
        Map<String, VisitState> visits = new HashMap<>();
        Deque<String> path = new ArrayDeque<>();
        List<String> order = new ArrayList<>();
        for (String id : modules.keySet()) {
            visit(id, visits, path, order);
        }
        return order;
    }

    private void visit(String id, Map<String, VisitState> visits, Deque<String> path, List<String> order) {
        VisitState visit = visits.get(id);
        if (visit == VisitState.COMPLETE) {
            return;
        }
        if (visit == VisitState.VISITING) {
            List<String> cycle = new ArrayList<>();
            boolean inCycle = false;
            for (String entry : path) {
                if (entry.equals(id)) {
                    inCycle = true;
                }
                if (inCycle) {
                    cycle.add(entry);
                }
            }
            cycle.add(id);
            throw new ModuleLifecycleException("Circular module dependency detected: "
                    + String.join(" -> ", cycle));
        }

        RegisteredModule registered = modules.get(id);
        visits.put(id, VisitState.VISITING);
        path.addLast(id);
        for (String dependency : new TreeSet<>(registered.dependencies)) {
            if (!modules.containsKey(dependency)) {
                throw new ModuleLifecycleException(
                        "Module '" + id + "' requires missing module '" + dependency + "'"
                );
            }
            visit(dependency, visits, path, order);
        }
        path.removeLast();
        visits.put(id, VisitState.COMPLETE);
        order.add(id);
    }

    private void rollback(Throwable startupFailure, String failedModuleId) {
        stopActive(startupFailure, failedModuleId);
    }

    private ModuleLifecycleException stopActive(Throwable startupFailure, String failedModuleId) {
        ModuleLifecycleException shutdownFailure = null;
        for (int index = activeModules.size() - 1; index >= 0; index--) {
            RegisteredModule registered = activeModules.get(index);
            String id = registered.id;
            registered.state = ModuleState.DISABLING;
            boolean disableFailed = false;
            try {
                registered.module.onDisable(registered.context);
                logger.info("Disabled module '" + id + "'.");
            } catch (Exception failure) {
                disableFailed = true;
                logger.error("Module '" + id + "' failed to disable.", failure);
                if (startupFailure != null) {
                    startupFailure.addSuppressed(failure);
                } else {
                    if (shutdownFailure == null) {
                        shutdownFailure = new ModuleLifecycleException("One or more modules failed to disable");
                    }
                    shutdownFailure.addSuppressed(failure);
                }
            } finally {
                if (registered.context != null) {
                    registered.context.close();
                    registered.context = null;
                }
                if (disableFailed || id.equals(failedModuleId)) {
                    registered.state = ModuleState.FAILED;
                } else {
                    registered.state = ModuleState.DISABLED;
                }
            }
        }
        activeModules.clear();
        return shutdownFailure;
    }

    public enum ModuleState {
        REGISTERED,
        ENABLING,
        ENABLED,
        DISABLING,
        DISABLED,
        FAILED
    }

    private enum ManagerState {
        NEW,
        STARTING,
        STARTED,
        STOPPING,
        STOPPED,
        FAILED
    }

    private enum VisitState {
        VISITING,
        COMPLETE
    }

    private static final class RegisteredModule {
        private final String id;
        private final VaelithModule module;
        private final Set<String> dependencies;
        private ModuleContext context;
        private ModuleState state = ModuleState.REGISTERED;

        private RegisteredModule(String id, VaelithModule module, Set<String> dependencies) {
            this.id = id;
            this.module = module;
            this.dependencies = dependencies;
        }
    }
}
