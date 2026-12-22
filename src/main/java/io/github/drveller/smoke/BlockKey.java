package io.github.drveller.smoke;

import org.bukkit.World;

/**
 * Identifies one block position by world name and block coordinates.
 */
public record BlockKey(String world, int x, int y, int z) {

    public BlockKey above() {
        return new BlockKey(world, x, y + 1, z);
    }

    public BlockKey relative(int dx, int dy, int dz) {
        return new BlockKey(world, x + dx, y + dy, z + dz);
    }

    public int chunkX() {
        return x >> 4;
    }

    public int chunkZ() {
        return z >> 4;
    }

    public boolean isLoaded() {
        World w = org.bukkit.Bukkit.getWorld(world);
        return w != null && w.isChunkLoaded(chunkX(), chunkZ());
    }

    public static BlockKey of(org.bukkit.block.Block block) {
        return new BlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
    }

    public String coords() {
        return x + "," + y + "," + z;
    }

    public static BlockKey parse(String world, String coords) {
        String[] parts = coords.split(",");
        if (parts.length != 3) {
            return null;
        }
        try {
            return new BlockKey(world, Integer.parseInt(parts[0].trim()),
                    Integer.parseInt(parts[1].trim()), Integer.parseInt(parts[2].trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public String toString() {
        return world + "@" + coords();
    }
}
