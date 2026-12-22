package io.github.drveller.smoke;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /smoke command. Works from the console and from the game.
 */
public final class SmokeCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBS = List.of(
            "help", "reload", "tick", "stats", "info", "set", "add", "remove", "clear", "save");

    private final SmokePlugin plugin;
    private final SmokeManager manager;

    public SmokeCommand(SmokePlugin plugin, SmokeManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            help(sender, label);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help" -> help(sender, label);
            case "reload" -> {
                plugin.reloadSmoke();
                msg(sender, "Config reloaded. A = " + manager.settings().ticksPerCycle
                        + " ticks, B = " + manager.settings().smokePerSource
                        + ", C = " + manager.settings().maxValue
                        + ", X = " + manager.settings().debuffThreshold + ".");
            }
            case "tick" -> {
                manager.cycle();
                msg(sender, "One cycle done: " + manager.values().size()
                        + " smoke blocks, " + manager.sourceCount() + " sources.");
            }
            case "stats" -> msg(sender, "Smoke blocks: " + manager.values().size()
                    + ", sources: " + manager.sourceCount()
                    + ", cycles: " + manager.cycles()
                    + ", A = " + manager.settings().ticksPerCycle
                    + ", B = " + manager.settings().smokePerSource
                    + ", C = " + manager.settings().maxValue
                    + ", X = " + manager.settings().debuffThreshold + ".");
            case "save" -> {
                manager.save();
                msg(sender, "Smoke data saved.");
            }
            case "info", "set", "add", "remove" -> coordinateCommand(sender, sub, args);
            case "clear" -> {
                String world = args.length > 1 ? args[1] : null;
                if (world != null && Bukkit.getWorld(world) == null) {
                    msg(sender, "Unknown world: " + world);
                    return true;
                }
                int removed = manager.clear(world);
                msg(sender, "Removed " + removed + " smoke blocks"
                        + (world == null ? "" : " in " + world) + ".");
            }
            default -> help(sender, label);
        }
        return true;
    }

    private void coordinateCommand(CommandSender sender, String sub, String[] args) {
        int needed = sub.equals("info") || sub.equals("remove") ? 4 : 5;
        if (args.length < needed) {
            msg(sender, "Usage: /smoke " + sub + " <x> <y> <z>"
                    + (needed == 5 ? " <value>" : "") + " [world]");
            return;
        }
        World world = world(sender, args.length > needed ? args[needed] : null);
        if (world == null) {
            msg(sender, "Unknown world. Add a world name: /smoke " + sub + " ... <world>");
            return;
        }
        Integer x = parseInt(args[1]);
        Integer y = parseInt(args[2]);
        Integer z = parseInt(args[3]);
        if (x == null || y == null || z == null) {
            msg(sender, "Coordinates must be whole numbers.");
            return;
        }
        BlockKey key = new BlockKey(world.getName(), x, y, z);
        switch (sub) {
            case "info" -> msg(sender, key.world() + " " + key.coords()
                    + " has smoke " + manager.get(key) + "/" + manager.settings().maxValue);
            case "remove" -> {
                manager.remove(key);
                msg(sender, "Smoke removed at " + key.world() + " " + key.coords() + ".");
            }
            default -> {
                Integer value = parseInt(args[4]);
                if (value == null) {
                    msg(sender, "The value must be a whole number.");
                    return;
                }
                if (sub.equals("set")) {
                    manager.set(key, value);
                    msg(sender, "Smoke at " + key.world() + " " + key.coords()
                            + " set to " + manager.get(key) + ".");
                } else {
                    int now = manager.addValue(key, value);
                    msg(sender, "Smoke at " + key.world() + " " + key.coords()
                            + " is now " + now + ".");
                }
            }
        }
    }

    private World world(CommandSender sender, String name) {
        if (name != null && !name.isBlank()) {
            return Bukkit.getWorld(name);
        }
        if (sender instanceof Player player) {
            return player.getWorld();
        }
        List<World> worlds = Bukkit.getWorlds();
        return worlds.isEmpty() ? null : worlds.getFirst();
    }

    private Integer parseInt(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void help(CommandSender sender, String label) {
        msg(sender, "Commands:");
        msg(sender, "/" + label + " reload - reload config.yml");
        msg(sender, "/" + label + " tick - run one smoke cycle now");
        msg(sender, "/" + label + " stats - show counters and A/B/C/X");
        msg(sender, "/" + label + " info <x> <y> <z> [world]");
        msg(sender, "/" + label + " set <x> <y> <z> <value> [world]");
        msg(sender, "/" + label + " add <x> <y> <z> <value> [world]");
        msg(sender, "/" + label + " remove <x> <y> <z> [world]");
        msg(sender, "/" + label + " clear [world]");
        msg(sender, "/" + label + " save - save data.yml now");
    }

    private void msg(CommandSender sender, String text) {
        sender.sendMessage(manager.prefixComponent()
                .append(LegacyComponentSerializer.legacyAmpersand().deserialize("&f" + text)));
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String sub : SUBS) {
                if (sub.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    out.add(sub);
                }
            }
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("clear") && args.length == 2) {
            return worldNames(args[1]);
        }
        if ((sub.equals("info") || sub.equals("remove")) && args.length == 5) {
            return worldNames(args[4]);
        }
        if ((sub.equals("set") || sub.equals("add")) && args.length == 6) {
            return worldNames(args[5]);
        }
        return out;
    }

    private List<String> worldNames(String prefix) {
        List<String> out = new ArrayList<>();
        for (World world : Bukkit.getWorlds()) {
            if (world.getName().toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) {
                out.add(world.getName());
            }
        }
        return out;
    }
}
