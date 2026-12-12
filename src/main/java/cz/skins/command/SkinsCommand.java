package cz.skins.command;

import cz.skins.SkinsPlugin;
import cz.skins.util.TextUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class SkinsCommand implements CommandExecutor, TabCompleter {

    private final SkinsPlugin plugin;

    public SkinsCommand(SkinsPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        String prefix = plugin.getConfig().getString("messages.prefix", "");

        if (!(sender instanceof Player player)) {
            sender.sendMessage(TextUtil.parse(prefix + plugin.getConfig().getString("messages.player-only", "")));
            return true;
        }

        if (!player.hasPermission("skins.gui")) {
            player.sendMessage(TextUtil.parse(prefix + plugin.getConfig().getString("messages.no-permission", "")));
            return true;
        }

        plugin.getGuiManager().openMainGui(player);
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                @NotNull String label, @NotNull String[] args) {
        return List.of();
    }
}
