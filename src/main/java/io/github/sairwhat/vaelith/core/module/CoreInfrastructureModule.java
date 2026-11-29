package io.github.sairwhat.vaelith.core.module;

import io.github.sairwhat.vaelith.core.config.CoreConfiguration;
import io.github.sairwhat.vaelith.core.scheduler.VaelithScheduler;

import java.util.Objects;
import java.util.Set;

public final class CoreInfrastructureModule implements VaelithModule {
    private final CoreConfiguration configuration;
    private final VaelithScheduler scheduler;

    public CoreInfrastructureModule(CoreConfiguration configuration, VaelithScheduler scheduler) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
    }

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
        context.registerService(CoreConfiguration.class, configuration);
        context.registerService(VaelithScheduler.class, scheduler);
    }

    @Override
    public void onDisable(ModuleContext context) {
        // Core services are released by the owning module context.
    }
}
