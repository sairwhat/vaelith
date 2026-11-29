package io.github.sairwhat.vaelith.core.storage;

import io.github.sairwhat.vaelith.core.logging.VaelithLogger;
import io.github.sairwhat.vaelith.core.module.ModuleContext;
import io.github.sairwhat.vaelith.core.module.VaelithModule;
import io.github.sairwhat.vaelith.core.scheduler.VaelithScheduler;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Path;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletionException;

public final class StorageModule implements VaelithModule {
    private final JavaPlugin plugin;
    private final StorageConfiguration configuration;
    private final Path dataDirectory;
    private final VaelithScheduler scheduler;
    private StorageService storage;

    public StorageModule(
            JavaPlugin plugin,
            StorageConfiguration configuration,
            Path dataDirectory,
            VaelithScheduler scheduler
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.dataDirectory = Objects.requireNonNull(dataDirectory, "dataDirectory");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
    }

    @Override
    public String id() {
        return "storage";
    }

    @Override
    public Set<String> dependencies() {
        return Set.of("core");
    }

    @Override
    public void onEnable(ModuleContext context) {
        VaelithLogger logger = context.logger();
        storage = StorageServiceFactory.start(configuration, dataDirectory, System.getenv(), logger);
        context.registerService(StorageService.class, storage);
        logger.info("Storage initialization started asynchronously for " + configuration.provider() + ".");
        storage.ready().whenComplete((ignored, failure) -> {
            if (failure == null) {
                logger.info("Storage provider " + configuration.provider() + " is ready.");
                return;
            }
            StorageState currentState = storage.state();
            if (currentState == StorageState.CLOSING || currentState == StorageState.CLOSED) {
                return;
            }
            Throwable cause = failure;
            while (cause instanceof CompletionException && cause.getCause() != null) {
                cause = cause.getCause();
            }
            logger.warning("Required storage initialization failed (" + cause.getClass().getSimpleName()
                    + "); Vaelith will be disabled.");
            try {
                scheduler.scheduleGlobal(0, () -> plugin.getServer().getPluginManager().disablePlugin(plugin));
            } catch (RuntimeException schedulingFailure) {
                logger.warning("Could not schedule fail-closed plugin shutdown ("
                        + schedulingFailure.getClass().getSimpleName() + ").");
            }
        });
    }

    @Override
    public void onDisable(ModuleContext context) {
        if (storage != null) {
            storage.close();
            storage = null;
        }
    }
}
