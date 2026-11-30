package io.github.sairwhat.vaelith;

import io.github.sairwhat.vaelith.core.config.CoreConfiguration;
import io.github.sairwhat.vaelith.core.identity.PlayerIdentityConfiguration;
import io.github.sairwhat.vaelith.core.identity.PlayerIdentityModule;
import io.github.sairwhat.vaelith.core.logging.VaelithLogger;
import io.github.sairwhat.vaelith.core.module.CoreInfrastructureModule;
import io.github.sairwhat.vaelith.core.module.ModuleLifecycleException;
import io.github.sairwhat.vaelith.core.module.ModuleManager;
import io.github.sairwhat.vaelith.core.scheduler.PaperVaelithScheduler;
import io.github.sairwhat.vaelith.core.scheduler.TaskHandle;
import io.github.sairwhat.vaelith.core.scheduler.VaelithScheduler;
import io.github.sairwhat.vaelith.core.service.ServiceRegistry;
import io.github.sairwhat.vaelith.core.storage.StorageConfiguration;
import io.github.sairwhat.vaelith.core.storage.StorageModule;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.util.Objects;

public final class VaelithPlugin extends JavaPlugin implements CommandExecutor {
    private VaelithLogger logger;
    private ModuleManager moduleManager;
    private VaelithScheduler scheduler;

    @Override
    public void onEnable() {
        logger = new VaelithLogger(getLogger(), "Core");
        try {
            saveDefaultConfig();
            getConfig().options().copyDefaults(true);
            CoreConfiguration configuration = CoreConfiguration.from(getConfig());
            StorageConfiguration storageConfiguration = StorageConfiguration.from(getConfig());
            PlayerIdentityConfiguration identityConfiguration = PlayerIdentityConfiguration.from(getConfig());
            ServiceRegistry services = new ServiceRegistry();
            scheduler = new PaperVaelithScheduler(this, getServer(), configuration, logger.child("Scheduler"));
            moduleManager = new ModuleManager(services, logger.child("Modules"));
            moduleManager.register(new CoreInfrastructureModule(configuration, scheduler));
            moduleManager.register(new StorageModule(
                    this,
                    storageConfiguration,
                    getDataFolder().toPath(),
                    scheduler
            ));
            moduleManager.register(new PlayerIdentityModule(this, identityConfiguration, scheduler));
            moduleManager.start();

            PluginCommand command = Objects.requireNonNull(getCommand("vaelith"), "vaelith command is missing");
            command.setExecutor(this);
            logger.info("Vaelith " + getPluginMeta().getVersion() + " enabled.");
        } catch (RuntimeException failure) {
            logger.error("Startup failed; cleaning up core infrastructure.", failure);
            stopRuntime();
            throw failure;
        }
    }

    @Override
    public void onDisable() {
        stopRuntime();
        if (logger != null) {
            logger.info("Vaelith disabled.");
        }
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        if (args.length == 0) {
            sender.sendMessage("Vaelith " + getPluginMeta().getVersion() + " is running.");
            return true;
        }
        if (!args[0].equalsIgnoreCase("scheduler-check")) {
            sender.sendMessage("Usage: /vaelith [scheduler-check [delay-ticks]]");
            return true;
        }
        if (!sender.hasPermission("vaelith.admin")) {
            sender.sendMessage("You do not have permission to run scheduler diagnostics.");
            return true;
        }
        long delayTicks = 20;
        if (args.length > 2) {
            sender.sendMessage("Usage: /vaelith scheduler-check [delay-ticks]");
            return true;
        }
        if (args.length == 2) {
            try {
                delayTicks = Long.parseLong(args[1]);
            } catch (NumberFormatException invalid) {
                sender.sendMessage("Delay must be a whole number between 1 and 1200 ticks.");
                return true;
            }
        }
        if (delayTicks < 1 || delayTicks > 1200) {
            sender.sendMessage("Delay must be between 1 and 1200 ticks.");
            return true;
        }
        runSchedulerDiagnostic(sender, delayTicks);
        return true;
    }

    private void runSchedulerDiagnostic(CommandSender sender, long delayTicks) {
        logger.info("Scheduler diagnostic queued for GLOBAL context.");
        scheduler.scheduleGlobal(delayTicks, () -> {
            verifyOwnership("GLOBAL", getServer().isGlobalTickThread());
        });

        long asyncDelayMillis = delayTicks * 50L;
        logger.info("Scheduler diagnostic queued for ASYNC context.");
        scheduler.scheduleAsync(
                Duration.ofMillis(asyncDelayMillis),
                () -> {
                    if (getServer().isGlobalTickThread()) {
                        throw new IllegalStateException("Async task ran on the global tick thread");
                    }
                    logger.info("Scheduler diagnostic verified ASYNC context outside the global tick thread.");
                }
        );

        if (sender instanceof Player player) {
            logger.info("Scheduler diagnostic queued for ENTITY context.");
            scheduler.scheduleEntity(
                    player,
                    delayTicks,
                    entity -> {
                        verifyOwnership("ENTITY", getServer().isOwnedByCurrentRegion(entity));
                        var location = entity.getLocation().clone();
                        scheduler.scheduleRegion(
                                location,
                                0,
                                () -> verifyOwnership("REGION", getServer().isOwnedByCurrentRegion(location))
                        );
                        logger.info("Scheduler diagnostic queued for REGION context.");
                    },
                    () -> logger.warning("Scheduler diagnostic entity retired before execution.")
            );
        } else {
            sender.sendMessage("Global/async checks queued. Run this command as a player for region/entity checks.");
        }

        TaskHandle cancellationCheck = scheduler.scheduleGlobal(
                delayTicks + 20,
                () -> logger.error("Cancelled scheduler diagnostic task unexpectedly executed.",
                        new IllegalStateException("cancelled task callback ran"))
        );
        if (!cancellationCheck.cancel()) {
            throw new IllegalStateException("Scheduler diagnostic task could not be cancelled");
        }
        logger.info("Scheduler diagnostic cancellation check passed.");
        sender.sendMessage("Scheduler diagnostics queued; inspect the Vaelith log for context results.");
    }

    private void verifyOwnership(String context, boolean owned) {
        if (!owned) {
            throw new IllegalStateException("Scheduler callback did not run in its " + context + " context");
        }
        logger.info("Scheduler diagnostic verified ownership in " + context + " context.");
    }

    private void stopRuntime() {
        if (scheduler != null) {
            try {
                scheduler.close();
            } catch (RuntimeException failure) {
                logShutdownFailure("Scheduler shutdown failed.", failure);
            }
        }
        if (moduleManager != null) {
            try {
                moduleManager.close();
            } catch (ModuleLifecycleException failure) {
                logShutdownFailure("Module shutdown failed.", failure);
            }
        }
    }

    private void logShutdownFailure(String message, RuntimeException failure) {
        if (logger != null) {
            logger.error(message, failure);
        } else {
            getLogger().severe(message + " " + failure.getMessage());
        }
    }
}
