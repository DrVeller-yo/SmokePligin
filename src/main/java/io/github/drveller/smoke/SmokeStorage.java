package io.github.drveller.smoke;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.logging.Level;

/**
 * Saves and loads the smoke values of every block to data.yml.
 */
public final class SmokeStorage {

    private final SmokePlugin plugin;
    private final File file;

    public SmokeStorage(SmokePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
    }

    public void load(Map<BlockKey, Integer> target) {
        target.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection worlds = yaml.getConfigurationSection("worlds");
        if (worlds == null) {
            return;
        }
        int count = 0;
        for (String world : worlds.getKeys(false)) {
            ConfigurationSection blocks = worlds.getConfigurationSection(world);
            if (blocks == null) {
                continue;
            }
            for (String coords : blocks.getKeys(false)) {
                BlockKey key = BlockKey.parse(world, coords);
                int value = blocks.getInt(coords, 0);
                if (key != null && value > 0) {
                    target.put(key, value);
                    count++;
                }
            }
        }
        plugin.getLogger().info("Loaded " + count + " smoke blocks.");
    }

    public void save(Map<BlockKey, Integer> source) {
        YamlConfiguration yaml = new YamlConfiguration();
        int count = 0;
        for (Map.Entry<BlockKey, Integer> entry : source.entrySet()) {
            BlockKey key = entry.getKey();
            int value = entry.getValue();
            if (value <= 0) {
                continue;
            }
            yaml.set("worlds." + key.world() + "." + key.coords(), value);
            count++;
        }
        try {
            if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
                plugin.getLogger().warning("Cannot create the plugin folder.");
            }
            yaml.save(file);
            plugin.getLogger().info("Saved " + count + " smoke blocks.");
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Cannot save data.yml", e);
        }
    }

    public void delete() {
        if (file.exists() && !file.delete()) {
            plugin.getLogger().warning("Cannot delete data.yml.");
        }
    }
}
