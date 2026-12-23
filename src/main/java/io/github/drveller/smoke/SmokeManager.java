package io.github.drveller.smoke;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Lightable;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

/**
 * Owns the smoke data, runs the smoke cycle, tracks sources and applies debuffs.
 */
public final class SmokeManager {

    private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final int[][] NEIGHBOURS = {
            {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}};
    private static final int CONNECTED_LIMIT = 4096;

    /** One active particle debug view. A null origin means every smoke block. */
    private record DebugView(String world, BlockKey origin, long expiresAt) {
    }

    private final SmokePlugin plugin;
    private final SmokeStorage storage;
    private final Map<BlockKey, Integer> smoke = new HashMap<>();
    private final Set<BlockKey> sources = new HashSet<>();
    private final Map<String, PotionEffectType> effectCache = new HashMap<>();
    private final Map<String, Particle> particleCache = new HashMap<>();
    private final List<DebugView> debugViews = new ArrayList<>();

    private SmokeSettings settings;
    private BukkitTask task;
    private BukkitTask debugTask;
    private long cycles;

    public SmokeManager(SmokePlugin plugin, SmokeSettings settings) {
        this.plugin = plugin;
        this.settings = settings;
        this.storage = new SmokeStorage(plugin);
    }

    public SmokeSettings settings() {
        return settings;
    }

    public Map<BlockKey, Integer> values() {
        return smoke;
    }

    public int sourceCount() {
        return sources.size();
    }

    public long cycles() {
        return cycles;
    }

    public void load() {
        if (settings.persist) {
            storage.load(smoke);
        }
        refreshSources();
    }

    public void save() {
        storage.save(smoke);
    }

    public void applySettings(SmokeSettings newSettings) {
        this.settings = newSettings;
        sources.clear();
        startTask();
    }

    /** Starts or restarts the repeating smoke cycle task. */
    public void startTask() {
        stopTask();
        int period = settings.ticksPerCycle;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::cycle, period, period);
        int refresh = settings.debugRefreshTicks;
        debugTask = Bukkit.getScheduler().runTaskTimer(plugin, this::renderDebug, refresh, refresh);
    }

    public void stopTask() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (debugTask != null) {
            debugTask.cancel();
            debugTask = null;
        }
    }

    /** One full cycle: move existing smoke top to bottom, then add smoke from sources. */
    public void cycle() {
        try {
            processExisting();
            emitFromSources();
            applyDebuffs();
            renderSmokeParticles();
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "Smoke cycle failed", t);
        }
        cycles++;
        if (settings.saveEveryCycles > 0 && cycles % settings.saveEveryCycles == 0) {
            storage.save(smoke);
        }
        if (settings.broadcastCycle) {
            Bukkit.getConsoleSender().sendMessage(prefix() + "Cycle " + cycles + ": "
                    + smoke.size() + " smoke blocks, " + sources.size() + " sources.");
        }
    }

    private void processExisting() {
        List<BlockKey> order = new ArrayList<>(smoke.keySet());
        order.sort(Comparator.comparingInt(BlockKey::y).reversed());
        int handled = 0;
        for (BlockKey key : order) {
            if (settings.maxBlocksPerCycle > 0 && handled >= settings.maxBlocksPerCycle) {
                break;
            }
            Integer value = smoke.remove(key);
            if (value == null || value <= 0) {
                continue;
            }
            handled++;
            moveSmoke(key, value);
        }
    }

    private void moveSmoke(BlockKey key, int value) {
        World world = Bukkit.getWorld(key.world());
        if (world == null || !world.isChunkLoaded(key.chunkX(), key.chunkZ())) {
            put(key, value);
            return;
        }
        if (key.y() > settings.maxY || key.y() < settings.minY) {
            put(key, value);
            return;
        }
        Block block = world.getBlockAt(key.x(), key.y(), key.z());
        if (!isAirLike(block)) {
            // a solid block now fills this position, the smoke is gone
            return;
        }
        if (isUnderOpenSky(world, key)) {
            // open sky removes the smoke
            return;
        }

        BlockKey above = key.above();
        if (canReceive(world, above)) {
            int accepted = addAccepted(above, value);
            if (accepted < value) {
                // the rest stays here, smoke never disappears while it moves
                put(key, get(key) + (value - accepted));
            }
            return;
        }

        List<BlockKey> freeSides = new ArrayList<>(4);
        for (int[] side : SIDES) {
            BlockKey target = key.relative(side[0], 0, side[2]);
            if (canReceive(world, target)) {
                freeSides.add(target);
            }
        }
        if (freeSides.isEmpty()) {
            put(key, value);
            return;
        }

        int parts = freeSides.size() + 1;
        int share = value / parts;
        int rest = value % parts;
        if (share <= 0) {
            put(key, value);
            return;
        }
        put(key, share + rest);
        int overflow = 0;
        for (BlockKey target : freeSides) {
            overflow += share - addAccepted(target, share);
        }
        // A side that is almost full takes less. The extra goes back here first,
        // then to any side that still has room, so no smoke is lost.
        if (overflow > 0) {
            int room = settings.maxValue - get(key);
            int back = Math.min(room, overflow);
            if (back > 0) {
                put(key, get(key) + back);
                overflow -= back;
            }
            for (BlockKey target : freeSides) {
                if (overflow <= 0) {
                    break;
                }
                overflow -= addAccepted(target, overflow);
            }
        }
    }

    /** Config key of a source type, or null when the block is not a source. */
    private String sourceKey(Material material) {
        return switch (material) {
            case FURNACE -> "furnace";
            case BLAST_FURNACE -> "blast-furnace";
            case SMOKER -> "smoker";
            case CAMPFIRE, SOUL_CAMPFIRE -> "campfire";
            default -> null;
        };
    }

    /** Smoke that one source type adds per cycle. */
    public int amountFor(Material material) {
        return settings.sourceAmount(sourceKey(material));
    }

    private void emitFromSources() {
        refreshSources();
        for (BlockKey key : sources) {
            World world = Bukkit.getWorld(key.world());
            if (world == null) {
                sources.remove(key);
                continue;
            }
            if (!settings.worldAllowed(key.world())
                    || !world.isChunkLoaded(key.chunkX(), key.chunkZ())) {
                continue;
            }
            Block block = world.getBlockAt(key.x(), key.y(), key.z());
            if (!isSmokeSource(block.getType())) {
                sources.remove(key);
                continue;
            }
            if (!isWorking(block)) {
                continue;
            }
            if (settings.requireRoof && isUnderOpenSky(world, key)) {
                continue;
            }
            BlockKey above = key.above();
            if (above.y() > settings.maxY) {
                continue;
            }
            int amount = amountFor(block.getType());
            if (amount <= 0) {
                continue;
            }
            if (!canAdd(world, above)) {
                continue;
            }
            add(above, amount);
        }
    }

    private void applyDebuffs() {
        if (settings.effects.isEmpty() && !settings.actionBar) {
            return;
        }
        LegacyComponentSerializer legacy = LegacyComponentSerializer.legacyAmpersand();
        for (World world : Bukkit.getWorlds()) {
            if (!settings.worldAllowed(world.getName())) {
                continue;
            }
            for (Player player : world.getPlayers()) {
                // the head block counts, not the feet block
                Location head = player.getEyeLocation();
                BlockKey key = new BlockKey(world.getName(),
                        head.getBlockX(), head.getBlockY(), head.getBlockZ());
                int value = smoke.getOrDefault(key, 0);
                SmokeSettings.DebuffLevel level = settings.debuffLevel(value);
                if (level == null) {
                    continue;
                }
                for (SmokeSettings.EffectSetting effect : level.effects()) {
                    PotionEffectType type = resolveEffect(effect.type());
                    if (type == null) {
                        continue;
                    }
                    player.addPotionEffect(new PotionEffect(type, effect.duration(),
                            effect.amplifier(), true, false, true));
                }
                if (settings.actionBar) {
                    String template = level.actionBarText() != null && !level.actionBarText().isBlank()
                            ? level.actionBarText()
                            : settings.actionBarText;
                    String text = template
                            .replace("{value}", String.valueOf(value))
                            .replace("{max}", String.valueOf(settings.maxValue));
                    player.sendActionBar(legacy.deserialize(text));
                }
            }
        }
    }

    private PotionEffectType resolveEffect(String name) {
        return effectCache.computeIfAbsent(name.toLowerCase(Locale.ROOT), id -> {
            NamespacedKey key = NamespacedKey.minecraft(id);
            PotionEffectType type = Registry.EFFECT.get(key);
            if (type == null) {
                plugin.getLogger().warning("Unknown potion effect in config: " + name);
            }
            return type;
        });
    }

    // -------------------------------------------------------------- particles

    private void renderSmokeParticles() {
        if (!settings.particlesEnabled) {
            return;
        }
        Particle particle = particle(settings.particleType);
        if (particle == null) {
            return;
        }
        for (Map.Entry<BlockKey, Integer> entry : smoke.entrySet()) {
            if (entry.getValue() > settings.particleThreshold) {
                drawParticle(entry.getKey(), particle, settings.particleCount, settings.particleSpread);
            }
        }
    }

    private void drawParticle(BlockKey key, Particle particle, int count, double spread) {
        World world = Bukkit.getWorld(key.world());
        if (world == null || !world.isChunkLoaded(key.chunkX(), key.chunkZ())) {
            return;
        }
        world.spawnParticle(particle, key.x() + 0.5, key.y() + 0.5, key.z() + 0.5,
                count, spread, spread, spread, 0.0);
    }

    private Particle particle(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return particleCache.computeIfAbsent(name.toLowerCase(Locale.ROOT), id -> {
            Particle found = Registry.PARTICLE_TYPE.get(NamespacedKey.minecraft(id));
            if (found == null) {
                plugin.getLogger().warning("Unknown particle in config: " + name);
            }
            return found;
        });
    }

    /** Shows every smoke block as particles for the given time. A null world means all worlds. */
    public void debugAll(String worldName, int seconds) {
        debugViews.removeIf(view -> view.origin() == null && java.util.Objects.equals(view.world(), worldName));
        debugViews.add(new DebugView(worldName, null, System.currentTimeMillis() + seconds * 1000L));
    }

    /** Shows the smoke cloud connected to one block as particles. */
    public void debugFrom(BlockKey origin, int seconds) {
        debugViews.removeIf(view -> view.origin() != null && view.origin().equals(origin));
        debugViews.add(new DebugView(origin.world(), origin, System.currentTimeMillis() + seconds * 1000L));
    }

    public void clearDebug() {
        debugViews.clear();
    }

    public int debugViewCount() {
        return debugViews.size();
    }

    private void renderDebug() {
        if (debugViews.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        debugViews.removeIf(view -> view.expiresAt() <= now);
        Particle allParticle = particle(settings.debugAllParticle);
        Particle originParticle = particle(settings.debugOriginParticle);

        for (DebugView view : List.copyOf(debugViews)) {
            if (view.origin() == null) {
                if (allParticle == null) {
                    continue;
                }
                for (Map.Entry<BlockKey, Integer> entry : smoke.entrySet()) {
                    BlockKey key = entry.getKey();
                    if (view.world() != null && !view.world().equals(key.world())) {
                        continue;
                    }
                    drawParticle(key, allParticle, 1, 0.1);
                }
            } else if (originParticle != null) {
                for (BlockKey key : connected(view.origin())) {
                    int level = 1 + (int) Math.round(4.0 * get(key) / settings.maxValue);
                    drawParticle(key, originParticle, level, 0.3);
                }
            }
        }
    }

    /** All smoke blocks connected to the origin through a face, including the origin. */
    public List<BlockKey> connected(BlockKey origin) {
        List<BlockKey> found = new ArrayList<>();
        if (get(origin) <= 0) {
            return found;
        }
        Set<BlockKey> seen = new HashSet<>();
        ArrayDeque<BlockKey> queue = new ArrayDeque<>();
        queue.add(origin);
        seen.add(origin);
        while (!queue.isEmpty() && found.size() < CONNECTED_LIMIT) {
            BlockKey key = queue.poll();
            found.add(key);
            for (int[] offset : NEIGHBOURS) {
                BlockKey next = key.relative(offset[0], offset[1], offset[2]);
                if (!next.world().equals(origin.world()) || !seen.add(next)) {
                    continue;
                }
                if (get(next) > 0) {
                    queue.add(next);
                }
            }
        }
        return found;
    }

    // ------------------------------------------------------------------ data

    public int get(BlockKey key) {
        return smoke.getOrDefault(key, 0);
    }

    public void set(BlockKey key, int value) {
        put(key, Math.min(value, settings.maxValue));
    }

    public int addValue(BlockKey key, int amount) {
        int next = Math.min(settings.maxValue, get(key) + Math.max(0, amount));
        put(key, next);
        return next;
    }

    public void remove(BlockKey key) {
        smoke.remove(key);
    }

    public int clear(String worldName) {
        int before = smoke.size();
        if (worldName == null) {
            smoke.clear();
        } else {
            smoke.keySet().removeIf(key -> key.world().equals(worldName));
        }
        return before - smoke.size();
    }

    private void put(BlockKey key, int value) {
        if (value <= 0) {
            smoke.remove(key);
        } else {
            smoke.put(key, Math.min(value, settings.maxValue));
        }
    }

    /** Adds smoke and returns how much was really stored (the rest did not fit). */
    private int addAccepted(BlockKey key, int amount) {
        int current = get(key);
        int next = Math.min(settings.maxValue, current + amount);
        if (next > 0) {
            smoke.put(key, next);
        }
        return next - current;
    }

    private void add(BlockKey key, int amount) {
        int next = Math.min(settings.maxValue, get(key) + amount);
        if (next > 0) {
            smoke.put(key, next);
        }
    }

    private boolean canReceive(World world, BlockKey key) {
        return canAdd(world, key) && (settings.merge || get(key) == 0);
    }

    private boolean canAdd(World world, BlockKey key) {
        if (!world.isChunkLoaded(key.chunkX(), key.chunkZ())) {
            return false;
        }
        if (key.y() > settings.maxY || key.y() < settings.minY) {
            return false;
        }
        Block block = world.getBlockAt(key.x(), key.y(), key.z());
        if (!isAirLike(block)) {
            return false;
        }
        return get(key) < settings.maxValue;
    }

    private boolean isAirLike(Block block) {
        return block.isPassable();
    }

    public boolean isUnderOpenSky(World world, BlockKey key) {
        if (settings.skyMode == SmokeSettings.SkyMode.LIGHT) {
            return world.getBlockAt(key.x(), key.y(), key.z()).getLightFromSky() >= 15;
        }
        HeightMap map = settings.ignoreLeaves
                ? HeightMap.MOTION_BLOCKING_NO_LEAVES
                : HeightMap.MOTION_BLOCKING;
        return world.getHighestBlockYAt(key.x(), key.z(), map) <= key.y();
    }

    // --------------------------------------------------------------- sources

    public boolean isSmokeSource(Material material) {
        return switch (material) {
            case FURNACE -> settings.furnaces;
            case BLAST_FURNACE -> settings.blastFurnaces;
            case SMOKER -> settings.smokers;
            case CAMPFIRE, SOUL_CAMPFIRE -> settings.campfires;
            default -> false;
        };
    }

    private boolean isWorking(Block block) {
        return block.getBlockData() instanceof Lightable lightable && lightable.isLit();
    }

    /** Amounts of all source types, for command output. */
    public String amountSummary() {
        return "furnace=" + settings.sourceAmount("furnace")
                + ", blast-furnace=" + settings.sourceAmount("blast-furnace")
                + ", smoker=" + settings.sourceAmount("smoker")
                + ", campfire=" + settings.sourceAmount("campfire");
    }

    /** Reads every loaded chunk and collects the working sources. */
    public void refreshSources() {
        sources.clear();
        for (World world : Bukkit.getWorlds()) {
            if (!settings.worldAllowed(world.getName())) {
                continue;
            }
            for (org.bukkit.Chunk chunk : world.getLoadedChunks()) {
                for (BlockState state : chunk.getTileEntities()) {
                    if (isSmokeSource(state.getType())) {
                        sources.add(BlockKey.of(state.getBlock()));
                    }
                }
            }
        }
    }

    public String prefix() {
        return settings.prefix;
    }

    public Component prefixComponent() {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(settings.prefix);
    }
}
