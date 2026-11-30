package io.github.sairwhat.vaelith.core.identity;

import io.github.sairwhat.vaelith.core.module.ModuleContext;
import io.github.sairwhat.vaelith.core.module.VaelithModule;
import io.github.sairwhat.vaelith.core.scheduler.VaelithScheduler;
import io.github.sairwhat.vaelith.core.storage.StorageService;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Clock;
import java.util.Objects;
import java.util.Set;

public final class PlayerIdentityModule implements VaelithModule {
    private final JavaPlugin plugin;
    private final PlayerIdentityConfiguration configuration;
    private final VaelithScheduler scheduler;
    private PlayerIdentityService identities;
    private PlayerIdentityListener listener;

    public PlayerIdentityModule(
            JavaPlugin plugin,
            PlayerIdentityConfiguration configuration,
            VaelithScheduler scheduler
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
    }

    @Override
    public String id() {
        return "player-identity";
    }

    @Override
    public Set<String> dependencies() {
        return Set.of("storage");
    }

    @Override
    public void onEnable(ModuleContext context) {
        identities = new PlayerIdentityServiceImpl(
                context.requireService(StorageService.class),
                configuration,
                Clock.systemUTC()
        );
        context.registerService(PlayerIdentityService.class, identities);
        listener = new PlayerIdentityListener(
                plugin,
                identities,
                scheduler,
                context.logger(),
                configuration.maximumOnlineSessions()
        );
        plugin.getServer().getPluginManager().registerEvents(listener, plugin);
        context.logger().info(
                "Player identity initialized for tenant '" + configuration.profileScope().tenantId()
                        + "' and network '" + configuration.profileScope().networkId() + "'."
        );
    }

    @Override
    public void onDisable(ModuleContext context) {
        if (listener != null) {
            listener.close();
            listener = null;
        }
        if (identities != null) {
            identities.close();
            identities = null;
            context.logger().info(
                    "Player identity shutdown cleared active sessions and invalidated pending session loads."
            );
        }
    }
}
