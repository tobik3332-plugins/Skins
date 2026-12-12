package cz.skins.command;

import cz.skins.SkinsPlugin;
import cz.skins.model.SkinData;
import cz.skins.util.TextUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.profile.PlayerTextures;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

public class AskinCommand implements CommandExecutor, TabCompleter {

    private final SkinsPlugin plugin;

    public AskinCommand(SkinsPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            send(sender, plugin.getConfig().getString("messages.usage-askin", ""));
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        switch (sub) {
            case "reload" -> handleReload(sender);
            case "addskin" -> handleAddSkin(sender, args);
            case "list" -> handleList(sender);
            case "delete" -> handleDelete(sender, args);
            case "rename" -> handleRenameTrigger(sender, args);
            default -> send(sender, plugin.getConfig().getString("messages.usage-askin", ""));
        }
        return true;
    }

    private void handleReload(CommandSender sender) {
        if (!sender.hasPermission("skins.reload")) {
            send(sender, plugin.getConfig().getString("messages.no-permission", ""));
            return;
        }
        plugin.reloadAll();
        send(sender, plugin.getConfig().getString("messages.reload-success", ""));
    }

    private void handleAddSkin(CommandSender sender, String[] args) {
        if (!sender.hasPermission("skins.admin.add")) {
            send(sender, plugin.getConfig().getString("messages.no-permission", ""));
            return;
        }
        if (args.length < 4) {
            send(sender, plugin.getConfig().getString("messages.usage-addskin", ""));
            return;
        }

        String rawName = args[1];
        String urlStr = args[2];
        String modelStr = args[3];
        String permission = args.length >= 5 ? args[4] : null;

        try {
            URI uri = URI.create(urlStr);
            if (uri.getScheme() == null || (!uri.getScheme().equalsIgnoreCase("http") && !uri.getScheme().equalsIgnoreCase("https"))
                    || uri.getHost() == null) {
                send(sender, plugin.getConfig().getString("messages.invalid-url", ""));
                return;
            }
        } catch (Exception e) {
            send(sender, plugin.getConfig().getString("messages.invalid-url", ""));
            return;
        }

        PlayerTextures.SkinModel model;
        if (modelStr.equalsIgnoreCase("slim")) {
            model = PlayerTextures.SkinModel.SLIM;
        } else if (modelStr.equalsIgnoreCase("classic")) {
            model = PlayerTextures.SkinModel.CLASSIC;
        } else {
            send(sender, plugin.getConfig().getString("messages.invalid-model", ""));
            return;
        }

        if (plugin.getSkinManager().skinExists(rawName)) {
            send(sender, plugin.getConfig().getString("messages.skin-already-exists", "")
                    .replace("%skin%", TextUtil.stripColors(rawName)));
            return;
        }

        send(sender, plugin.getConfig().getString("messages.skin-generating", "")
                .replace("%skin%", rawName));

        plugin.getSkinManager().addSkinAsync(rawName, urlStr, model, permission).thenAccept(success ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (success) {
                        if (permission != null && !permission.isBlank()) {
                            send(sender, plugin.getConfig().getString("messages.skin-added-perm", "")
                                    .replace("%skin%", rawName)
                                    .replace("%model%", model.name().toLowerCase(Locale.ROOT))
                                    .replace("%permission%", permission));
                        } else {
                            send(sender, plugin.getConfig().getString("messages.skin-added", "")
                                    .replace("%skin%", rawName)
                                    .replace("%model%", model.name().toLowerCase(Locale.ROOT)));
                        }
                    } else {
                        send(sender, plugin.getConfig().getString("messages.skin-generate-failed", "")
                                .replace("%skin%", rawName));
                    }
                })
        );
    }

    private void handleList(CommandSender sender) {
        if (!sender.hasPermission("skins.admin.list")) {
            send(sender, plugin.getConfig().getString("messages.no-permission", ""));
            return;
        }

        Collection<SkinData> all = plugin.getSkinManager().getAllSkins();
        if (all.isEmpty()) {
            send(sender, plugin.getConfig().getString("messages.list-empty", ""));
            return;
        }

        String header = plugin.getConfig().getString("messages.list-header", "")
                .replace("%count%", String.valueOf(all.size()));
        sender.sendMessage(TextUtil.parse(header));

        String entryFmt = plugin.getConfig().getString("messages.list-entry-format", " - %display% (%id%) ");
        String pencilText = plugin.getConfig().getString("messages.list-pencil-icon", "&e[✎]");
        String pencilHover = plugin.getConfig().getString("messages.list-pencil-hover", "&eKlikni pro úpravu názvu skinu");
        String trashText = plugin.getConfig().getString("messages.list-trash-icon", "&c[🗑]");
        String trashHover = plugin.getConfig().getString("messages.list-trash-hover", "&cKlikni pro smazání skinu");

        for (SkinData skin : all) {
            String lineText = entryFmt
                    .replace("%display%", skin.getDisplayName())
                    .replace("%id%", skin.getId())
                    .replace("%model%", skin.getModel().name().toLowerCase(Locale.ROOT));

            Component pencil = TextUtil.parse(pencilText)
                    .hoverEvent(HoverEvent.showText(TextUtil.parse(pencilHover)))
                    .clickEvent(ClickEvent.runCommand("/askin rename " + skin.getId()));

            Component trash = TextUtil.parse(trashText)
                    .hoverEvent(HoverEvent.showText(TextUtil.parse(trashHover)))
                    .clickEvent(ClickEvent.runCommand("/askin delete " + skin.getId()));

            Component fullLine = TextUtil.parse(lineText)
                    .append(pencil)
                    .append(Component.space())
                    .append(trash);

            sender.sendMessage(fullLine);
        }

        String footer = plugin.getConfig().getString("messages.list-footer", "");
        if (!footer.isBlank()) {
            sender.sendMessage(TextUtil.parse(footer));
        }
    }

    private void handleDelete(CommandSender sender, String[] args) {
        if (!sender.hasPermission("skins.admin.delete")) {
            send(sender, plugin.getConfig().getString("messages.no-permission", ""));
            return;
        }
        if (args.length < 2) {
            send(sender, plugin.getConfig().getString("messages.usage-delete", ""));
            return;
        }

        String skinId = args[1];
        SkinData skin = plugin.getSkinManager().getSkin(skinId);
        if (skin == null) {
            send(sender, plugin.getConfig().getString("messages.skin-not-found", "")
                    .replace("%skin%", skinId));
            return;
        }

        if (!(sender instanceof Player player)) {
            plugin.getSkinManager().deleteSkin(skin.getId());
            send(sender, plugin.getConfig().getString("messages.delete-success", "")
                    .replace("%skin%", skin.getId()));
            return;
        }

        boolean confirmed = plugin.getSkinManager().checkOrStartDeleteConfirmation(player.getUniqueId(), skin.getId());
        if (!confirmed) {
            send(player, plugin.getConfig().getString("messages.delete-confirm", "")
                    .replace("%skin%", skin.getId()));
        } else {
            plugin.getSkinManager().deleteSkin(skin.getId());
            send(player, plugin.getConfig().getString("messages.delete-success", "")
                    .replace("%skin%", skin.getId()));
        }
    }

    private void handleRenameTrigger(CommandSender sender, String[] args) {
        if (!sender.hasPermission("skins.admin.list")) {
            send(sender, plugin.getConfig().getString("messages.no-permission", ""));
            return;
        }
        if (!(sender instanceof Player player)) {
            send(sender, plugin.getConfig().getString("messages.player-only", ""));
            return;
        }
        if (args.length < 2) {
            return;
        }

        String skinId = args[1];
        SkinData skin = plugin.getSkinManager().getSkin(skinId);
        if (skin == null) {
            send(player, plugin.getConfig().getString("messages.skin-not-found", "")
                    .replace("%skin%", skinId));
            return;
        }

        plugin.getSkinManager().setPendingRename(player.getUniqueId(), skin.getId());
        send(player, plugin.getConfig().getString("messages.rename-prompt", "")
                .replace("%skin%", skin.getId()));
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                @NotNull String label, @NotNull String[] args) {
        List<String> completions = new ArrayList<>();

        if (args.length == 1) {
            if (sender.hasPermission("skins.reload")) completions.add("reload");
            if (sender.hasPermission("skins.admin.add")) completions.add("addskin");
            if (sender.hasPermission("skins.admin.list")) completions.add("list");
            if (sender.hasPermission("skins.admin.delete")) completions.add("delete");
            return filter(completions, args[0]);
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        if (args.length == 2) {
            if (sub.equals("delete") && sender.hasPermission("skins.admin.delete")) {
                for (SkinData skin : plugin.getSkinManager().getAllSkins()) {
                    completions.add(skin.getId());
                }
                return filter(completions, args[1]);
            }
            if (sub.equals("addskin") && sender.hasPermission("skins.admin.add")) {
                return List.of("<název_skinu>");
            }
        }

        if (args.length == 3 && sub.equals("addskin") && sender.hasPermission("skins.admin.add")) {
            return List.of("https://textures.minecraft.net/texture/");
        }

        if (args.length == 4 && sub.equals("addskin") && sender.hasPermission("skins.admin.add")) {
            completions.add("classic");
            completions.add("slim");
            return filter(completions, args[3]);
        }

        if (args.length == 5 && sub.equals("addskin") && sender.hasPermission("skins.admin.add")) {
            return List.of("<permise>");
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
