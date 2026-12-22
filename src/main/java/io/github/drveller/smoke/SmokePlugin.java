package io.github.drveller.smoke;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * SmokePligin main class.
 */
public final class SmokePlugin extends JavaPlugin {

    private SmokeManager manager;
    private SmokeSettings settings;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = SmokeSettings.load(getConfig());
        manager = new SmokeManager(this, settings);
        manager.load();

        PluginCommand smokeCommand = getCommand("smoke");
        if (smokeCommand != null) {
            SmokeCommand executor = new SmokeCommand(this, manager);
            smokeCommand.setExecutor(executor);
            smokeCommand.setTabCompleter(executor);
        } else {
            getLogger().severe("Command 'smoke' is missing from plugin.yml.");
        }

        manager.startTask();
        getLogger().info("SmokePligin enabled. A = " + settings.ticksPerCycle
                + ", C = " + settings.maxValue
                + ", debuff levels at " + settings.levelSummary()
                + ", amounts: furnace=" + settings.sourceAmount("furnace")
                + ", blast-furnace=" + settings.sourceAmount("blast-furnace")
                + ", smoker=" + settings.sourceAmount("smoker")
                + ", campfire=" + settings.sourceAmount("campfire") + ".");
    }

    @Override
    public void onDisable() {
        if (manager != null) {
            manager.stopTask();
            if (settings != null && settings.persist) {
                manager.save();
            }
        }
    }

    /** Called by /smoke reload: reads config.yml again and restarts the task. */
    public void reloadSmoke() {
        reloadConfig();
        settings = SmokeSettings.load(getConfig());
        manager.applySettings(settings);
    }
}
