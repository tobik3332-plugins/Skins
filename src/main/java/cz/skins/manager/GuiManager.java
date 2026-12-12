package cz.skins.manager;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import cz.skins.SkinsPlugin;
import cz.skins.model.SkinData;
import cz.skins.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class GuiManager {

    private static final Collator CZECH_COLLATOR = Collator.getInstance(Locale.forLanguageTag("cs-CZ"));

    static {
        CZECH_COLLATOR.setStrength(Collator.SECONDARY);
    }

    private static final Comparator<SkinData> ALPHABETICAL_COMPARATOR = Comparator
            .comparing((SkinData skin) -> TextUtil.stripColors(skin.getDisplayName()), CZECH_COLLATOR)
            .thenComparing(SkinData::getId, CZECH_COLLATOR);

    public enum GuiType {
        MAIN,
        FAVORITES,
        DATABASE
    }

    public static class SkinsGuiHolder implements InventoryHolder {
        private final GuiType type;
        private final int page;
        private Inventory inventory;

        public SkinsGuiHolder(GuiType type, int page) {
            this.type = type;
            this.page = page;
        }

        public GuiType getType() {
            return type;
        }

        public int getPage() {
            return page;
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    private final SkinsPlugin plugin;
    private final NamespacedKey actionKey;
    private final NamespacedKey skinIdKey;
    private final NamespacedKey customKey;

    public GuiManager(SkinsPlugin plugin) {
        this.plugin = plugin;
        this.actionKey = new NamespacedKey(plugin, "gui_action");
        this.skinIdKey = new NamespacedKey(plugin, "skin_id");
        this.customKey = new NamespacedKey(plugin, "custom_item_key");
    }

    public void reloadCache() {
    }

    public NamespacedKey getActionKey() {
        return actionKey;
    }

    public NamespacedKey getSkinIdKey() {
        return skinIdKey;
    }

    public NamespacedKey getCustomKey() {
        return customKey;
    }

    public void openMainGui(Player player) {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("gui.main");
        if (sec == null) return;

        int size = normalizeSize(sec.getInt("size", 27));
        Component title = TextUtil.parse(sec.getString("title", "&8» &b&lMenu Skiny"));
        SkinsGuiHolder holder = new SkinsGuiHolder(GuiType.MAIN, 1);
        Inventory inv = Bukkit.createInventory(holder, size, title);
        holder.setInventory(inv);

        fillEmptySlots(inv, sec.getConfigurationSection("fill-empty"));

        placeMenuButton(inv, sec.getConfigurationSection("items.favorites-button"), "OPEN_FAVORITES", null);
        placeMenuButton(inv, sec.getConfigurationSection("items.database-button"), "OPEN_DATABASE", null);
        placeMenuButton(inv, sec.getConfigurationSection("items.clear-skin-button"), "CLEAR_SKIN", null);

        placeCustomItems(inv, sec.getConfigurationSection("custom-items"), "gui.main.custom-items");

        player.openInventory(inv);
    }

    public void openFavoritesGui(Player player, int page) {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("gui.favorites");
        if (sec == null) return;

        List<SkinData> favorites = new ArrayList<>(plugin.getSkinManager().getFavoriteSkins(player.getUniqueId()));
        favorites.sort(ALPHABETICAL_COMPARATOR);
        openPagedSkinGui(player, GuiType.FAVORITES, sec, favorites, page, "gui.favorites.custom-items");
    }

    public void openDatabaseGui(Player player, int page) {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("gui.database");
        if (sec == null) return;

        List<SkinData> allSkins = new ArrayList<>(plugin.getSkinManager().getAllSkins());
        allSkins.sort(ALPHABETICAL_COMPARATOR);
        openPagedSkinGui(player, GuiType.DATABASE, sec, allSkins, page, "gui.database.custom-items");
    }

    private void openPagedSkinGui(Player player, GuiType type, ConfigurationSection sec,
                                  List<SkinData> items, int requestedPage, String customPath) {
        int size = normalizeSize(sec.getInt("size", 54));
        List<Integer> skinSlots = sec.getIntegerList("skin-slots");
        if (skinSlots.isEmpty()) {
            skinSlots = List.of(10, 11, 12, 13, 14, 15, 16);
        }

        int perPage = skinSlots.size();
        int maxPage = Math.max(1, (int) Math.ceil((double) items.size() / perPage));
        int page = Math.max(1, Math.min(requestedPage, maxPage));

        String rawTitle = sec.getString("title", "&bSkiny")
                .replace("%page%", String.valueOf(page))
                .replace("%max_page%", String.valueOf(maxPage));
        Component title = TextUtil.parse(rawTitle);

        SkinsGuiHolder holder = new SkinsGuiHolder(type, page);
        Inventory inv = Bukkit.createInventory(holder, size, title);
        holder.setInventory(inv);

        fillEmptySlots(inv, sec.getConfigurationSection("fill-empty"));

        int startIndex = (page - 1) * perPage;
        for (int i = 0; i < perPage; i++) {
            int dataIndex = startIndex + i;
            if (dataIndex >= items.size()) break;

            int slot = skinSlots.get(i);
            if (slot < 0 || slot >= size) continue;

            SkinData skin = items.get(dataIndex);
            inv.setItem(slot, buildSkinHead(player, skin, sec));
        }

        placeMenuButton(inv, sec.getConfigurationSection("navigation.back-button"), "BACK_MAIN", null);
        if (page > 1) {
            placeMenuButton(inv, sec.getConfigurationSection("navigation.previous-page"), "PREV_PAGE", null);
        }
        if (page < maxPage) {
            placeMenuButton(inv, sec.getConfigurationSection("navigation.next-page"), "NEXT_PAGE", null);
        }

        placeCustomItems(inv, sec.getConfigurationSection("custom-items"), customPath);

        player.openInventory(inv);
    }

    private ItemStack buildSkinHead(Player viewer, SkinData skin, ConfigurationSection guiSec) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        if (meta != null) {
            ProfileProperty signedProp = plugin.getSkinManager().getSignedProperty(skin);
            if (signedProp != null) {
                PlayerProfile profile = Bukkit.createProfile(UUID.randomUUID(), "SkinPreview");
                profile.setProperty(signedProp);
                meta.setPlayerProfile(profile);
            }

            boolean isFav = plugin.getSkinManager().isFavorite(viewer.getUniqueId(), skin.getId());
            String favYes = plugin.getConfig().getString("gui.database.favorite-yes", "&aAno");
            String favNo = plugin.getConfig().getString("gui.database.favorite-no", "&7Ne");
            String favStatus = isFav ? favYes : favNo;

            boolean canUse = plugin.getSkinManager().canUseSkin(viewer, skin);
            String accessAllowed = plugin.getConfig().getString("gui.database.access-allowed", "&aDostupný");
            String accessDenied = plugin.getConfig().getString("gui.database.access-denied", "&cVyžaduje permisi");
            String accessStatus = canUse ? accessAllowed : accessDenied;

            String nameTpl = guiSec.getString("skin-item.name", "&r%display%");
            meta.displayName(TextUtil.parse(replacePlaceholders(nameTpl, skin, favStatus, accessStatus)));

            List<String> rawLore = guiSec.getStringList("skin-item.lore");
            List<Component> lore = new ArrayList<>(rawLore.size());
            for (String line : rawLore) {
                lore.add(TextUtil.parse(replacePlaceholders(line, skin, favStatus, accessStatus)));
            }
            meta.lore(lore);

            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "SELECT_SKIN");
            meta.getPersistentDataContainer().set(skinIdKey, PersistentDataType.STRING, skin.getId());
            head.setItemMeta(meta);
        }
        return head;
    }

    private String replacePlaceholders(String text, SkinData skin, String favStatus, String accessStatus) {
        return text
                .replace("%display%", skin.getDisplayName())
                .replace("%id%", skin.getId())
                .replace("%model%", skin.getModel().name().toLowerCase())
                .replace("%favorite_status%", favStatus)
                .replace("%access_status%", accessStatus);
    }

    private void fillEmptySlots(Inventory inv, ConfigurationSection fillSec) {
        if (fillSec == null || !fillSec.getBoolean("enabled", false)) return;

        ItemStack filler = buildConfiguredItem(
                fillSec.getString("material", "GRAY_STAINED_GLASS_PANE"),
                fillSec.getString("name", " "),
                fillSec.getStringList("lore")
        );
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler.clone());
        }
    }

    private void placeMenuButton(Inventory inv, ConfigurationSection btnSec, String action, String extraData) {
        if (btnSec == null) return;
        int slot = btnSec.getInt("slot", -1);
        if (slot < 0 || slot >= inv.getSize()) return;

        ItemStack item = buildConfiguredItem(
                btnSec.getString("material", "STONE"),
                btnSec.getString("name", "&fTlačítko"),
                btnSec.getStringList("lore")
        );
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
            if (extraData != null) {
                meta.getPersistentDataContainer().set(skinIdKey, PersistentDataType.STRING, extraData);
            }
            item.setItemMeta(meta);
        }
        inv.setItem(slot, item);
    }

    private void placeCustomItems(Inventory inv, ConfigurationSection customSec, String basePath) {
        if (customSec == null) return;
        for (String key : customSec.getKeys(false)) {
            ConfigurationSection itemSec = customSec.getConfigurationSection(key);
            if (itemSec == null || !itemSec.getBoolean("enabled", true)) continue;

            int slot = itemSec.getInt("slot", -1);
            if (slot < 0 || slot >= inv.getSize()) continue;

            ItemStack item = buildConfiguredItem(
                    itemSec.getString("material", "STONE"),
                    itemSec.getString("name", "&fCustom Item"),
                    itemSec.getStringList("lore")
            );
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "CUSTOM_ITEM");
                meta.getPersistentDataContainer().set(customKey, PersistentDataType.STRING, basePath + "." + key);
                item.setItemMeta(meta);
            }
            inv.setItem(slot, item);
        }
    }

    private ItemStack buildConfiguredItem(String materialSpec, String name, List<String> loreLines) {
        ItemStack item = plugin.getNexoHook().createItem(materialSpec);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse(name));
            meta.lore(TextUtil.parseList(loreLines));
            item.setItemMeta(meta);
        }
        return item;
    }

    private int normalizeSize(int size) {
        int clamped = Math.max(9, Math.min(54, size));
        return (clamped % 9 == 0) ? clamped : ((clamped / 9) + 1) * 9;
    }
}
