package io.github.sairwhat.vaelith.core.config;

import org.bukkit.configuration.ConfigurationSection;

import java.util.Objects;

public record CoreConfiguration(int maxPendingTasks, int maxPendingAsyncTasks) {
    private static final int MAX_PENDING_TASKS_LIMIT = 100_000;

    public CoreConfiguration {
        if (maxPendingTasks < 1 || maxPendingTasks > MAX_PENDING_TASKS_LIMIT) {
            throw new CoreConfigurationException(
                    "core.scheduler.max-pending-tasks must be between 1 and " + MAX_PENDING_TASKS_LIMIT
            );
        }
        if (maxPendingAsyncTasks < 1 || maxPendingAsyncTasks > maxPendingTasks) {
            throw new CoreConfigurationException(
                    "core.scheduler.max-pending-async-tasks must be between 1 and max-pending-tasks"
            );
        }
    }

    public static CoreConfiguration from(ConfigurationSection root) {
        Objects.requireNonNull(root, "root");
        ConfigurationSection scheduler = root.getConfigurationSection("core.scheduler");
        if (scheduler == null) {
            throw new CoreConfigurationException("Missing required configuration section: core.scheduler");
        }
        return new CoreConfiguration(
                readInteger(scheduler, "max-pending-tasks"),
                readInteger(scheduler, "max-pending-async-tasks")
        );
    }

    private static int readInteger(ConfigurationSection section, String key) {
        String path = "core.scheduler." + key;
        Object raw = section.get(key);
        if (!(raw instanceof Byte || raw instanceof Short || raw instanceof Integer || raw instanceof Long)) {
            throw new CoreConfigurationException(path + " must be an integer");
        }
        long numeric = ((Number) raw).longValue();
        if (numeric < Integer.MIN_VALUE || numeric > Integer.MAX_VALUE) {
            throw new CoreConfigurationException(path + " must be an integer");
        }
        return (int) numeric;
    }
}
