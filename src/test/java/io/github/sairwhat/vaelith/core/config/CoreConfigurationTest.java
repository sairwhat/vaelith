package io.github.sairwhat.vaelith.core.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CoreConfigurationTest {
    @Test
    void loadsValidatedSchedulerLimits() {
        YamlConfiguration yaml = validConfiguration();

        CoreConfiguration configuration = CoreConfiguration.from(yaml);

        assertEquals(128, configuration.maxPendingTasks());
        assertEquals(32, configuration.maxPendingAsyncTasks());
    }

    @Test
    void rejectsMissingAndNonIntegerValuesInsteadOfFallingBack() {
        assertThrows(CoreConfigurationException.class,
                () -> CoreConfiguration.from(new YamlConfiguration()));

        YamlConfiguration yaml = validConfiguration();
        yaml.set("core.scheduler.max-pending-async-tasks", "32");
        assertThrows(CoreConfigurationException.class, () -> CoreConfiguration.from(yaml));

        yaml.set("core.scheduler.max-pending-async-tasks", 32.0);
        assertThrows(CoreConfigurationException.class, () -> CoreConfiguration.from(yaml));
    }

    @Test
    void rejectsOutOfRangeAndInconsistentLimits() {
        assertThrows(CoreConfigurationException.class, () -> new CoreConfiguration(0, 1));
        assertThrows(CoreConfigurationException.class, () -> new CoreConfiguration(101, 102));
        assertThrows(CoreConfigurationException.class, () -> new CoreConfiguration(100_001, 1));
    }

    private static YamlConfiguration validConfiguration() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("core.scheduler.max-pending-tasks", 128);
        yaml.set("core.scheduler.max-pending-async-tasks", 32);
        return yaml;
    }
}
