package cz.skins;

import cz.skins.command.AskinCommand;
import cz.skins.command.SkinCommand;
import cz.skins.command.SkinsCommand;
import cz.skins.hook.NexoHook;
import cz.skins.listener.GuiListener;
import cz.skins.listener.PlayerListener;
import cz.skins.manager.GuiManager;
import cz.skins.manager.SkinManager;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class SkinsPlugin extends JavaPlugin {

    private static SkinsPlugin instance;
    private NexoHook nexoHook;
    private SkinManager skinManager;
    private GuiManager guiManager;

    @Override
    public void onEnable() {
        instance = this;

        saveDefaultConfig();
        this.nexoHook = new NexoHook(this);
        this.skinManager = new SkinManager(this);
        this.guiManager = new GuiManager(this);

        registerCommands();
        getServer().getPluginManager().registerEvents(new GuiListener(this), this);
        getServer().getPluginManager().registerEvents(new PlayerListener(this), this);

        getLogger().info("Plugin Skins byl uspesne aktivovan!");
    }

    @Override
    public void onDisable() {
        if (skinManager != null) {
            skinManager.saveAllSync();
        }
        getLogger().info("Plugin Skins byl vypnut.");
    }

    public void reloadAll() {
        reloadConfig();
        nexoHook.refresh();
        skinManager.loadSkins();
        guiManager.reloadCache();
    }

    private void registerCommands() {
        PluginCommand skinsCmd = getCommand("skins");
        if (skinsCmd != null) {
            SkinsCommand executor = new SkinsCommand(this);
            skinsCmd.setExecutor(executor);
            skinsCmd.setTabCompleter(executor);
        }

        PluginCommand skinCmd = getCommand("skin");
        if (skinCmd != null) {
            SkinCommand executor = new SkinCommand(this);
            skinCmd.setExecutor(executor);
            skinCmd.setTabCompleter(executor);
        }

        PluginCommand askinCmd = getCommand("askin");
        if (askinCmd != null) {
            AskinCommand executor = new AskinCommand(this);
            askinCmd.setExecutor(executor);
            askinCmd.setTabCompleter(executor);
        }
    }

    public static SkinsPlugin getInstance() {
        return instance;
    }

    public NexoHook getNexoHook() {
        return nexoHook;
    }

    public SkinManager getSkinManager() {
        return skinManager;
    }

    public GuiManager getGuiManager() {
        return guiManager;
    }
}
