package cz.skins.listener;

import cz.skins.SkinsPlugin;
import cz.skins.manager.GuiManager;
import cz.skins.model.SkinData;
import cz.skins.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

public class GuiListener implements Listener {

    private final SkinsPlugin plugin;

    public GuiListener(SkinsPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof GuiManager.SkinsGuiHolder holder)) {
            return;
        }
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) {
            return;
        }

        ItemMeta meta = clicked.getItemMeta();
        GuiManager guiManager = plugin.getGuiManager();
        String action = meta.getPersistentDataContainer().get(guiManager.getActionKey(), PersistentDataType.STRING);
        if (action == null) {
            return;
        }

        switch (action) {
            case "OPEN_FAVORITES" -> guiManager.openFavoritesGui(player, 1);
            case "OPEN_DATABASE" -> guiManager.openDatabaseGui(player, 1);
            case "BACK_MAIN" -> guiManager.openMainGui(player);
            case "PREV_PAGE" -> {
                if (holder.getType() == GuiManager.GuiType.FAVORITES) {
                    guiManager.openFavoritesGui(player, holder.getPage() - 1);
                } else if (holder.getType() == GuiManager.GuiType.DATABASE) {
                    guiManager.openDatabaseGui(player, holder.getPage() - 1);
                }
            }
            case "NEXT_PAGE" -> {
                if (holder.getType() == GuiManager.GuiType.FAVORITES) {
                    guiManager.openFavoritesGui(player, holder.getPage() + 1);
                } else if (holder.getType() == GuiManager.GuiType.DATABASE) {
                    guiManager.openDatabaseGui(player, holder.getPage() + 1);
                }
            }
            case "CLEAR_SKIN" -> handleClearButton(player);
            case "SELECT_SKIN" -> {
                String skinId = meta.getPersistentDataContainer().get(guiManager.getSkinIdKey(), PersistentDataType.STRING);
                if (skinId != null) {
                    handleSkinClick(player, holder, skinId, event.isRightClick());
                }
            }
            case "CUSTOM_ITEM" -> {
                String path = meta.getPersistentDataContainer().get(guiManager.getCustomKey(), PersistentDataType.STRING);
                if (path != null) {
                    handleCustomItem(player, path);
                }
            }
        }
    }

    private void handleClearButton(Player player) {
        ConfigurationSection actionSec = plugin.getConfig().getConfigurationSection("gui.main.items.clear-skin-button.action");
        if (actionSec == null) {
            plugin.getSkinManager().clearSkin(player, true);
            player.closeInventory();
            return;
        }

        String command = actionSec.getString("command", "skin clear %player%");
        boolean silentConsole = actionSec.getBoolean("run-as-console-silent", true);
        boolean closeGui = actionSec.getBoolean("close-gui", true);

        if (closeGui) {
            player.closeInventory();
        }
        executeConfiguredCommand(player, command, silentConsole);
    }

    private void handleCustomItem(Player player, String configPath) {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection(configPath);
        if (sec == null) return;

        String command = sec.getString("command", "");
        boolean silentConsole = sec.getBoolean("run-as-console-silent", true);
        boolean closeGui = sec.getBoolean("close-gui", true);

        if (closeGui) {
            player.closeInventory();
        }
        if (!command.isBlank()) {
            executeConfiguredCommand(player, command, silentConsole);
        }
    }

    private void executeConfiguredCommand(Player player, String rawCommand, boolean silentConsole) {
        String parsed = rawCommand.replace("%player%", player.getName());
        if (parsed.startsWith("/")) {
            parsed = parsed.substring(1);
        }

        if (silentConsole) {
            CommandSender silentSender = Bukkit.createCommandSender(feedback -> {
            });
            Bukkit.dispatchCommand(silentSender, parsed);
        } else {
            player.performCommand(parsed);
        }
    }

    private void handleSkinClick(Player player, GuiManager.SkinsGuiHolder holder, String skinId, boolean rightClick) {
        SkinData skin = plugin.getSkinManager().getSkin(skinId);
        if (skin == null) {
            sendPrefixed(player, plugin.getConfig().getString("messages.skin-not-found", "").replace("%skin%", skinId));
            return;
        }

        if (rightClick) {
            boolean added = plugin.getSkinManager().toggleFavorite(player.getUniqueId(), skin.getId());
            String msgKey = added ? "messages.favorite-added" : "messages.favorite-removed";
            sendPrefixed(player, plugin.getConfig().getString(msgKey, "").replace("%skin%", skin.getDisplayName()));

            if (holder.getType() == GuiManager.GuiType.FAVORITES) {
                plugin.getGuiManager().openFavoritesGui(player, holder.getPage());
            } else if (holder.getType() == GuiManager.GuiType.DATABASE) {
                plugin.getGuiManager().openDatabaseGui(player, holder.getPage());
            }
        } else {
            if (!player.hasPermission("skins.set")) {
                sendPrefixed(player, plugin.getConfig().getString("messages.no-permission", ""));
                return;
            }
            if (!plugin.getSkinManager().canUseSkin(player, skin)) {
                sendPrefixed(player, plugin.getConfig().getString("messages.no-skin-permission", "")
                        .replace("%skin%", skin.getDisplayName()));
                return;
            }
            player.closeInventory();
            if (plugin.getSkinManager().applySkin(player, skin, true)) {
                sendPrefixed(player, plugin.getConfig().getString("messages.skin-set-self", "")
                        .replace("%skin%", skin.getDisplayName()));
            }
        }
    }

    private void sendPrefixed(Player player, String message) {
        String prefix = plugin.getConfig().getString("messages.prefix", "");
        player.sendMessage(TextUtil.parse(prefix + message));
    }
}
