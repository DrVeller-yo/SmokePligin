package io.github.drveller.smoke;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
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

    /** One debuff level: it works when the smoke is above the threshold. */
    public record DebuffLevel(int threshold, List<EffectSetting> effects, String actionBarText) {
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
    /** Smoke amount per source type: furnace, blast-furnace, smoker, campfire. */
    public final Map<String, Integer> sourceAmounts;
    public final Set<String> worlds;
    public final boolean allWorlds;

    public final SkyMode skyMode;
    public final boolean ignoreLeaves;

    public final List<EffectSetting> effects;
    /** Sorted by threshold, lowest first. */
    public final List<DebuffLevel> debuffLevels;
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
        Map<String, Integer> amounts = new LinkedHashMap<>();
        ConfigurationSection amountSection = c.getConfigurationSection("sources.amount");
        if (amountSection != null) {
            for (String key : amountSection.getKeys(false)) {
                amounts.put(key.toLowerCase(Locale.ROOT),
                        Math.max(0, amountSection.getInt(key, this.smokePerSource)));
            }
        }
        this.sourceAmounts = Map.copyOf(amounts);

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

        List<EffectSetting> list = readEffects(c.getList("debuffs.effects"));
        this.effects = List.copyOf(list);
        this.actionBar = c.getBoolean("debuffs.action-bar", true);
        this.actionBarText = c.getString("debuffs.action-bar-text", "&7Smoke: &c{value}&7/&c{max}");

        List<DebuffLevel> levels = new ArrayList<>();
        List<?> rawLevels = c.getList("debuffs.levels");
        if (rawLevels != null) {
            for (Object entry : rawLevels) {
                if (!(entry instanceof ConfigurationSection) && !(entry instanceof Map<?, ?>)) {
                    continue;
                }
                levels.add(new DebuffLevel(
                        Math.max(0, number(entry, "threshold", 0)),
                        readEffects(list(entry, "effects")),
                        text(entry, "action-bar-text", null)));
            }
        }
        if (levels.isEmpty() && this.debuffThreshold >= 0) {
            levels.add(new DebuffLevel(this.debuffThreshold, this.effects, null));
        }
        levels.sort(Comparator.comparingInt(DebuffLevel::threshold));
        this.debuffLevels = List.copyOf(levels);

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

    /** Effects of the highest level below this smoke value, or null. */
    public DebuffLevel debuffLevel(int value) {
        DebuffLevel found = null;
        for (DebuffLevel level : debuffLevels) {
            if (value > level.threshold()) {
                found = level;
            }
        }
        return found;
    }

    /** Smoke amount for one source key, or the global default. */
    public int sourceAmount(String key) {
        Integer amount = key == null ? null : sourceAmounts.get(key);
        return amount != null ? amount : smokePerSource;
    }

    /** Short list of level thresholds, for command output. */
    public String levelSummary() {
        StringBuilder text = new StringBuilder();
        for (DebuffLevel level : debuffLevels) {
            if (text.length() > 0) {
                text.append('/');
            }
            text.append(level.threshold() + 1);
        }
        return text.length() == 0 ? "none" : text.toString();
    }

    private static List<EffectSetting> readEffects(List<?> rawEffects) {
        List<EffectSetting> found = new ArrayList<>();
        if (rawEffects == null) {
            return found;
        }
        for (Object entry : rawEffects) {
            if (entry instanceof ConfigurationSection || entry instanceof Map<?, ?>) {
                String type = text(entry, "type", "");
                if (type.isBlank()) {
                    continue;
                }
                found.add(new EffectSetting(type.toUpperCase(Locale.ROOT),
                        Math.max(1, number(entry, "duration", 40)),
                        Math.max(0, number(entry, "amplifier", 0))));
            } else if (entry instanceof String type && !type.isBlank()) {
                found.add(new EffectSetting(type.toUpperCase(Locale.ROOT), 40, 0));
            }
        }
        return found;
    }

    // YAML lists hold plain maps, so read both sections and maps.
    private static Object raw(Object source, String key) {
        if (source instanceof ConfigurationSection section) {
            return section.get(key);
        }
        if (source instanceof Map<?, ?> map) {
            return map.get(key);
        }
        return null;
    }

    private static String text(Object source, String key, String fallback) {
        Object value = raw(source, key);
        return value == null ? fallback : String.valueOf(value);
    }

    private static int number(Object source, String key, int fallback) {
        Object value = raw(source, key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof String string) {
            try {
                return Integer.parseInt(string.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static List<?> list(Object source, String key) {
        Object value = raw(source, key);
        return value instanceof List<?> entries ? entries : null;
    }

    public boolean worldAllowed(String worldName) {
        return allWorlds || worlds.contains(worldName);
    }

    public boolean isFurnaceEnabled() {
        return furnaces;
    }
}
