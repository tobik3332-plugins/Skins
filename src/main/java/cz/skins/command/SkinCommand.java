package cz.skins.command;

import cz.skins.SkinsPlugin;
import cz.skins.model.SkinData;
import cz.skins.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SkinCommand implements CommandExecutor, TabCompleter {

    private final SkinsPlugin plugin;

    public SkinCommand(SkinsPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            send(sender, plugin.getConfig().getString("messages.usage-skin", ""));
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        if (sub.equals("clear")) {
            if (args.length == 1) {
                if (!(sender instanceof Player player)) {
                    send(sender, plugin.getConfig().getString("messages.player-only", ""));
                    return true;
                }
                if (!player.hasPermission("skins.clear")) {
                    send(sender, plugin.getConfig().getString("messages.no-permission", ""));
                    return true;
                }
                plugin.getSkinManager().clearSkin(player, true);
                send(player, plugin.getConfig().getString("messages.skin-cleared-self", ""));
                return true;
            } else {
                if (!sender.hasPermission("skins.admin.clear")) {
                    send(sender, plugin.getConfig().getString("messages.no-permission", ""));
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    send(sender, plugin.getConfig().getString("messages.player-not-found", "")
                            .replace("%player%", args[1]));
                    return true;
                }
                plugin.getSkinManager().clearSkin(target, true);
                send(sender, plugin.getConfig().getString("messages.skin-cleared-other", "")
                        .replace("%player%", target.getName()));
                return true;
            }
        }

        if (sub.equals("set")) {
            if (args.length < 2) {
                send(sender, plugin.getConfig().getString("messages.usage-skin", ""));
                return true;
            }

            String skinId = args[1];
            SkinData skin = plugin.getSkinManager().getSkin(skinId);
            if (skin == null) {
                send(sender, plugin.getConfig().getString("messages.skin-not-found", "")
                        .replace("%skin%", skinId));
                return true;
            }

            if (args.length == 2) {
                if (!(sender instanceof Player player)) {
                    send(sender, plugin.getConfig().getString("messages.player-only", ""));
                    return true;
                }
                if (!player.hasPermission("skins.set")) {
                    send(sender, plugin.getConfig().getString("messages.no-permission", ""));
                    return true;
                }
                if (!plugin.getSkinManager().canUseSkin(player, skin)) {
                    send(player, plugin.getConfig().getString("messages.no-skin-permission", "")
                            .replace("%skin%", skin.getDisplayName()));
                    return true;
                }
                if (plugin.getSkinManager().applySkin(player, skin, true)) {
                    send(player, plugin.getConfig().getString("messages.skin-set-self", "")
                            .replace("%skin%", skin.getDisplayName()));
                }
                return true;
            } else {
                if (!sender.hasPermission("skins.admin.set")) {
                    send(sender, plugin.getConfig().getString("messages.no-permission", ""));
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[2]);
                if (target == null) {
                    send(sender, plugin.getConfig().getString("messages.player-not-found", "")
                            .replace("%player%", args[2]));
                    return true;
                }
                if (plugin.getSkinManager().applySkin(target, skin, true)) {
                    send(sender, plugin.getConfig().getString("messages.skin-set-other", "")
                            .replace("%skin%", skin.getDisplayName())
                            .replace("%player%", target.getName()));
                }
                return true;
            }
        }

        send(sender, plugin.getConfig().getString("messages.usage-skin", ""));
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                @NotNull String label, @NotNull String[] args) {
        List<String> completions = new ArrayList<>();

        if (args.length == 1) {
            if (sender.hasPermission("skins.set") || sender.hasPermission("skins.admin.set")) {
                completions.add("set");
            }
            if (sender.hasPermission("skins.clear") || sender.hasPermission("skins.admin.clear")) {
                completions.add("clear");
            }
            return filter(completions, args[0]);
        }

        if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("set") && (sender.hasPermission("skins.set") || sender.hasPermission("skins.admin.set"))) {
                Player player = sender instanceof Player p ? p : null;
                for (SkinData skin : plugin.getSkinManager().getAllSkins()) {
                    if (player == null || sender.hasPermission("skins.admin.set")
                            || plugin.getSkinManager().canUseSkin(player, skin)) {
                        completions.add(skin.getId());
                    }
                }
                return filter(completions, args[1]);
            }
            if (sub.equals("clear") && sender.hasPermission("skins.admin.clear")) {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    completions.add(p.getName());
                }
                return filter(completions, args[1]);
            }
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("set") && sender.hasPermission("skins.admin.set")) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                completions.add(p.getName());
            }
            return filter(completions, args[2]);
        }

        return List.of();
    }

    private List<String> filter(List<String> list, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        for (String item : list) {
            if (item.toLowerCase(Locale.ROOT).startsWith(lower)) {
                result.add(item);
            }
        }
        return result;
    }

    private void send(CommandSender sender, String message) {
        String prefix = plugin.getConfig().getString("messages.prefix", "");
        sender.sendMessage(TextUtil.parse(prefix + message));
    }
}
