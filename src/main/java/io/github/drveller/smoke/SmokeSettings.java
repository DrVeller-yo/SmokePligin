package io.github.drveller.smoke;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Immutable view of config.yml.
 */
public final class SmokeSettings {

    public enum SkyMode {
        HIGHEST,
        LIGHT
    }

    public record EffectSetting(String type, int duration, int amplifier) {
    }

    public final int ticksPerCycle;
    public final int smokePerSource;
    public final int maxValue;
    public final int debuffThreshold;
    public final boolean merge;

    public final boolean furnaces;
    public final boolean campfires;
    public final boolean blastFurnaces;
    public final boolean smokers;
    public final boolean requireRoof;
    public final Set<String> worlds;
    public final boolean allWorlds;

    public final SkyMode skyMode;
    public final boolean ignoreLeaves;

    public final List<EffectSetting> effects;
    public final boolean actionBar;
    public final String actionBarText;

    public final boolean particlesEnabled;
    public final int particleThreshold;
    public final String particleType;
    public final int particleCount;
    public final double particleSpread;

    public final int debugRefreshTicks;
    public final int debugDefaultSeconds;
    public final String debugAllParticle;
    public final String debugOriginParticle;

    public final int saveEveryCycles;
    public final boolean persist;

    public final int maxY;
    public final int minY;
    public final int maxBlocksPerCycle;

    public final String prefix;
    public final boolean broadcastCycle;

    private SmokeSettings(FileConfiguration c) {
        this.ticksPerCycle = Math.max(1, c.getInt("smoke.ticks-per-cycle", 20));
        this.smokePerSource = Math.max(0, c.getInt("smoke.smoke-per-source", 1));
        this.maxValue = Math.max(1, c.getInt("smoke.max-value", 10));
        this.debuffThreshold = Math.max(0, c.getInt("smoke.debuff-threshold", 5));
        this.merge = c.getBoolean("smoke.merge", true);

        this.furnaces = c.getBoolean("sources.furnaces", true);
        this.campfires = c.getBoolean("sources.campfires", true);
        this.blastFurnaces = c.getBoolean("sources.blast-furnaces", true);
        this.smokers = c.getBoolean("sources.smokers", true);
        this.requireRoof = c.getBoolean("sources.require-roof", true);

        List<String> worldList = c.getStringList("sources.worlds");
        if (worldList.isEmpty()) {
            worldList = List.of("*");
        }
        Set<String> names = new LinkedHashSet<>();
        boolean all = false;
        for (String name : worldList) {
            if (name == null || name.isBlank()) {
                continue;
            }
            if (name.trim().equals("*")) {
                all = true;
            } else {
                names.add(name.trim());
            }
        }
        this.worlds = Set.copyOf(names);
        this.allWorlds = all;

        String mode = String.valueOf(c.getString("sky.mode", "highest")).toLowerCase(Locale.ROOT);
        this.skyMode = mode.equals("light") ? SkyMode.LIGHT : SkyMode.HIGHEST;
        this.ignoreLeaves = c.getBoolean("sky.ignore-leaves", false);

        List<EffectSetting> list = new ArrayList<>();
        List<?> rawEffects = c.getList("debuffs.effects");
        if (rawEffects != null) {
            for (Object entry : rawEffects) {
                if (entry instanceof ConfigurationSection section) {
                    String type = section.getString("type", "");
                    if (type.isBlank()) {
                        continue;
                    }
                    list.add(new EffectSetting(type.toUpperCase(Locale.ROOT),
                            Math.max(1, section.getInt("duration", 40)),
                            Math.max(0, section.getInt("amplifier", 0))));
                } else if (entry instanceof String text && !text.isBlank()) {
                    list.add(new EffectSetting(text.toUpperCase(Locale.ROOT), 40, 0));
                }
            }
        }
        this.effects = List.copyOf(list);
        this.actionBar = c.getBoolean("debuffs.action-bar", true);
        this.actionBarText = c.getString("debuffs.action-bar-text", "&7Smoke: &c{value}&7/&c{max}");

        this.particlesEnabled = c.getBoolean("particles.enabled", true);
        this.particleThreshold = c.getInt("particles.threshold", 5);
        this.particleType = c.getString("particles.type", "CAMPFIRE_COSY_SMOKE");
        this.particleCount = Math.max(1, c.getInt("particles.count", 1));
        this.particleSpread = Math.max(0.0, c.getDouble("particles.spread", 0.3));

        this.debugRefreshTicks = Math.max(1, c.getInt("debug.refresh-ticks", 10));
        this.debugDefaultSeconds = Math.max(1, c.getInt("debug.default-seconds", 30));
        this.debugAllParticle = c.getString("debug.all-particle", "SMOKE");
        this.debugOriginParticle = c.getString("debug.origin-particle", "FLAME");

        this.saveEveryCycles = Math.max(0, c.getInt("storage.save-every-cycles", 60));
        this.persist = c.getBoolean("storage.persist", true);

        this.maxY = c.getInt("limits.max-y", 320);
        this.minY = c.getInt("limits.min-y", -64);
        this.maxBlocksPerCycle = Math.max(0, c.getInt("limits.max-blocks-per-cycle", 20000));

        this.prefix = c.getString("messages.prefix", "&8[&7Smoke&8]&r ");
        this.broadcastCycle = c.getBoolean("messages.broadcast-cycle", false);
    }

    public static SmokeSettings load(FileConfiguration config) {
        return new SmokeSettings(config);
    }

    public boolean worldAllowed(String worldName) {
        return allWorlds || worlds.contains(worldName);
    }

    public boolean isFurnaceEnabled() {
        return furnaces;
    }
}
