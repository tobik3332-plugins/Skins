package cz.skins.listener;

import cz.skins.SkinsPlugin;
import cz.skins.util.TextUtil;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

import java.util.UUID;

public class PlayerListener implements Listener {

    private final SkinsPlugin plugin;

    public PlayerListener(SkinsPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        plugin.getSkinManager().loadPlayerData(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        plugin.getSkinManager().unloadPlayerData(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        plugin.getSkinManager().reapplyActiveSkin(event.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        plugin.getSkinManager().reapplyActiveSkin(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        plugin.getSkinManager().reapplyActiveSkin(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerGameModeChange(PlayerGameModeChangeEvent event) {
        plugin.getSkinManager().reapplyActiveSkin(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAsyncChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        if (!plugin.getSkinManager().hasPendingRename(uuid)) {
            return;
        }

        event.setCancelled(true);
        String skinId = plugin.getSkinManager().consumePendingRename(uuid);
        String input = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        String prefix = plugin.getConfig().getString("messages.prefix", "");

        if ("cancel".equalsIgnoreCase(input)) {
            String msg = plugin.getConfig().getString("messages.rename-cancelled", "");
            player.sendMessage(TextUtil.parse(prefix + msg));
            return;
        }

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (plugin.getSkinManager().renameSkin(skinId, input)) {
                String msg = plugin.getConfig().getString("messages.rename-success", "")
                        .replace("%skin%", skinId)
                        .replace("%display%", input);
                player.sendMessage(TextUtil.parse(prefix + msg));
            } else {
                String msg = plugin.getConfig().getString("messages.skin-not-found", "")
                        .replace("%skin%", skinId);
                player.sendMessage(TextUtil.parse(prefix + msg));
            }
        });
    }
}
