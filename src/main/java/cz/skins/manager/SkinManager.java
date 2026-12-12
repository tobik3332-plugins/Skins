package cz.skins.manager;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import cz.skins.SkinsPlugin;
import cz.skins.model.SkinData;
import cz.skins.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.profile.PlayerTextures;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class SkinManager {

    private final SkinsPlugin plugin;
    private final File skinsFile;
    private final File playerDataFolder;

    private final Map<String, SkinData> skins = new LinkedHashMap<>();
    private final Map<String, ProfileProperty> texturePropertyCache = new ConcurrentHashMap<>();
    private final Map<UUID, String> activePlayerSkins = new ConcurrentHashMap<>();
    private final Map<UUID, Set<String>> playerFavorites = new ConcurrentHashMap<>();
    private final Map<UUID, Set<ProfileProperty>> originalTextures = new ConcurrentHashMap<>();

    private final Map<UUID, PendingDelete> pendingDeletes = new ConcurrentHashMap<>();
    private final Map<UUID, String> pendingRenames = new ConcurrentHashMap<>();

    private Method refreshPlayerMethod;
    private boolean refreshMethodResolved = false;

    public SkinManager(SkinsPlugin plugin) {
        this.plugin = plugin;
        this.skinsFile = new File(plugin.getDataFolder(), "skins.yml");
        this.playerDataFolder = new File(plugin.getDataFolder(), "playerdata");
        if (!playerDataFolder.exists()) {
            playerDataFolder.mkdirs();
        }
        loadSkins();
    }

    public void loadSkins() {
        if (!skinsFile.exists()) {
            plugin.saveResource("skins.yml", false);
        }
        skins.clear();
        texturePropertyCache.clear();
        YamlConfiguration config = YamlConfiguration.loadConfiguration(skinsFile);
        ConfigurationSection section = config.getConfigurationSection("skins");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                String displayName = section.getString(key + ".display-name", key);
                String url = section.getString(key + ".url", "");
                String modelStr = section.getString(key + ".model", "CLASSIC");
                PlayerTextures.SkinModel model = "SLIM".equalsIgnoreCase(modelStr)
                        ? PlayerTextures.SkinModel.SLIM
                        : PlayerTextures.SkinModel.CLASSIC;
                SkinData data = new SkinData(key, displayName, url, model);
                skins.put(key.toLowerCase(Locale.ROOT), data);
                buildTextureProperty(data);
            }
        }
    }

    private ProfileProperty buildTextureProperty(SkinData skinData) {
        String cacheKey = skinData.getUrl() + "|" + skinData.getModel().name();
        return texturePropertyCache.computeIfAbsent(cacheKey, k -> {
            long timestamp = System.currentTimeMillis();
            String modelMeta = skinData.getModel() == PlayerTextures.SkinModel.SLIM
                    ? ",\"metadata\":{\"model\":\"slim\"}"
                    : "";
            String json = "{\"timestamp\":" + timestamp
                    + ",\"textures\":{\"SKIN\":{\"url\":\"" + escapeJson(skinData.getUrl()) + "\"" + modelMeta + "}}}";
            String base64 = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
            return new ProfileProperty("textures", base64);
        });
    }

    private String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public void saveSkinsAsync() {
        YamlConfiguration config = new YamlConfiguration();
        for (SkinData data : skins.values()) {
            String path = "skins." + data.getId();
            config.set(path + ".display-name", data.getDisplayName());
            config.set(path + ".url", data.getUrl());
            config.set(path + ".model", data.getModel().name());
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                config.save(skinsFile);
            } catch (IOException e) {
                plugin.getLogger().severe("Chyba při ukládání skins.yml: " + e.getMessage());
            }
        });
    }

    public void saveSkinsSync() {
        YamlConfiguration config = new YamlConfiguration();
        for (SkinData data : skins.values()) {
            String path = "skins." + data.getId();
            config.set(path + ".display-name", data.getDisplayName());
            config.set(path + ".url", data.getUrl());
            config.set(path + ".model", data.getModel().name());
        }
        try {
            config.save(skinsFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Chyba při ukládání skins.yml: " + e.getMessage());
        }
    }

    public Collection<SkinData> getAllSkins() {
        return Collections.unmodifiableCollection(skins.values());
    }

    public SkinData getSkin(String id) {
        if (id == null) return null;
        return skins.get(id.toLowerCase(Locale.ROOT));
    }

    public boolean addSkin(String rawDisplayName, String urlString, PlayerTextures.SkinModel model) {
        String cleanId = TextUtil.stripColors(rawDisplayName)
                .replaceAll("[^a-zA-Z0-9_-]", "_")
                .toLowerCase(Locale.ROOT);
        if (cleanId.isBlank()) {
            cleanId = "skin_" + (skins.size() + 1);
        }
        if (skins.containsKey(cleanId)) {
            return false;
        }
        SkinData data = new SkinData(cleanId, rawDisplayName, urlString, model);
        skins.put(cleanId, data);
        buildTextureProperty(data);
        saveSkinsAsync();
        return true;
    }

    public boolean deleteSkin(String id) {
        SkinData removed = skins.remove(id.toLowerCase(Locale.ROOT));
        if (removed != null) {
            saveSkinsAsync();
            return true;
        }
        return false;
    }

    public boolean renameSkin(String id, String newDisplayName) {
        SkinData data = getSkin(id);
        if (data == null) return false;
        data.setDisplayName(newDisplayName);
        saveSkinsAsync();
        return true;
    }

    public void cacheOriginalTextures(Player player) {
        originalTextures.computeIfAbsent(player.getUniqueId(), uuid -> {
            Set<ProfileProperty> props = new HashSet<>();
            for (ProfileProperty prop : player.getPlayerProfile().getProperties()) {
                if ("textures".equals(prop.getName())) {
                    props.add(new ProfileProperty(prop.getName(), prop.getValue(), prop.getSignature()));
                }
            }
            return props;
        });
    }

    public boolean applySkin(Player player, SkinData skinData, boolean playSound) {
        try {
            cacheOriginalTextures(player);
            if (!applyProfileTexture(player, skinData)) {
                return false;
            }

            activePlayerSkins.put(player.getUniqueId(), skinData.getId());
            savePlayerDataAsync(player.getUniqueId());

            if (playSound) {
                playSkinChangeSound(player);
            }
            return true;
        } catch (Exception e) {
            plugin.getLogger().warning("Nepodařilo se aplikovat skin '" + skinData.getId() + "': " + e.getMessage());
            return false;
        }
    }

    private boolean applyProfileTexture(Player player, SkinData skinData) {
        PlayerProfile profile = player.getPlayerProfile();
        ProfileProperty cachedProp = buildTextureProperty(skinData);
        profile.setProperty(cachedProp);

        try {
            PlayerTextures textures = profile.getTextures();
            URL url = URI.create(skinData.getUrl()).toURL();
            textures.setSkin(url, skinData.getModel());
            profile.setTextures(textures);
        } catch (Exception ignored) {
        }

        player.setPlayerProfile(profile);
        refreshPlayerVisual(player);
        return true;
    }

    public void clearSkin(Player player, boolean playSound) {
        PlayerProfile profile = player.getPlayerProfile();
        profile.removeProperty("textures");

        Set<ProfileProperty> savedOriginal = originalTextures.get(player.getUniqueId());
        if (savedOriginal != null && !savedOriginal.isEmpty()) {
            profile.setProperties(savedOriginal);
        }
        player.setPlayerProfile(profile);
        refreshPlayerVisual(player);

        activePlayerSkins.remove(player.getUniqueId());
        savePlayerDataAsync(player.getUniqueId());

        if (playSound) {
            playSkinChangeSound(player);
        }
    }

    /**
     * Lehce obnovi profil/entitu hrace bez zbytecneho zatezovani serveru.
     */
    public void reapplyActiveSkin(Player player) {
        if (player == null || !player.isOnline()) return;
        String activeId = activePlayerSkins.get(player.getUniqueId());
        if (activeId == null || activeId.isBlank()) return;

        SkinData skin = getSkin(activeId);
        if (skin == null) return;

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                applyProfileTexture(player, skin);
            }
        }, 2L);
    }

    private void refreshPlayerVisual(Player player) {
        if (!refreshMethodResolved) {
            refreshMethodResolved = true;
            try {
                Method m = player.getClass().getDeclaredMethod("refreshPlayer");
                m.setAccessible(true);
                refreshPlayerMethod = m;
            } catch (Exception ignored) {
                refreshPlayerMethod = null;
            }
        }
        if (refreshPlayerMethod != null) {
            try {
                refreshPlayerMethod.invoke(player);
            } catch (Exception ignored) {
            }
        }
    }

    public void playSkinChangeSound(Player player) {
        if (!plugin.getConfig().getBoolean("gui.skin-change-sound.enabled", true)) {
            return;
        }
        String soundName = plugin.getConfig().getString("gui.skin-change-sound.sound", "ENTITY_EXPERIENCE_ORB_PICKUP");
        float volume = (float) plugin.getConfig().getDouble("gui.skin-change-sound.volume", 1.0);
        float pitch = (float) plugin.getConfig().getDouble("gui.skin-change-sound.pitch", 1.2);
        plugin.getNexoHook().playSound(player, soundName, volume, pitch);
    }

    public void loadPlayerData(Player player) {
        UUID uuid = player.getUniqueId();
        cacheOriginalTextures(player);

        File file = new File(playerDataFolder, uuid + ".yml");
        if (!file.exists()) {
            return;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
            String activeId = cfg.getString("active-skin");
            List<String> favList = cfg.getStringList("favorites");

            Set<String> favSet = ConcurrentHashMap.newKeySet();
            for (String f : favList) {
                favSet.add(f.toLowerCase(Locale.ROOT));
            }
            playerFavorites.put(uuid, favSet);

            if (activeId != null && !activeId.isBlank()) {
                activePlayerSkins.put(uuid, activeId.toLowerCase(Locale.ROOT));
                SkinData skin = getSkin(activeId);
                if (skin != null) {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline()) {
                            applyProfileTexture(player, skin);
                        }
                    });
                }
            }
        });
    }

    public void unloadPlayerData(UUID uuid) {
        String activeId = activePlayerSkins.remove(uuid);
        List<String> favs = new ArrayList<>(playerFavorites.remove(uuid) != null ? playerFavorites.get(uuid) : Set.of());
        originalTextures.remove(uuid);
        pendingDeletes.remove(uuid);
        pendingRenames.remove(uuid);

        File file = new File(playerDataFolder, uuid + ".yml");
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            YamlConfiguration cfg = new YamlConfiguration();
            cfg.set("active-skin", activeId);
            cfg.set("favorites", favs);
            try {
                cfg.save(file);
            } catch (IOException e) {
                plugin.getLogger().warning("Chyba při ukládání playerdata pro " + uuid + ": " + e.getMessage());
            }
        });
    }

    public void savePlayerDataAsync(UUID uuid) {
        String activeId = activePlayerSkins.get(uuid);
        List<String> favs = new ArrayList<>(playerFavorites.getOrDefault(uuid, Set.of()));
        File file = new File(playerDataFolder, uuid + ".yml");

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            YamlConfiguration cfg = new YamlConfiguration();
            cfg.set("active-skin", activeId);
            cfg.set("favorites", favs);
            try {
                cfg.save(file);
            } catch (IOException e) {
                plugin.getLogger().warning("Chyba při ukládání playerdata pro " + uuid + ": " + e.getMessage());
            }
        });
    }

    public void savePlayerDataSync(UUID uuid) {
        String activeId = activePlayerSkins.get(uuid);
        List<String> favs = new ArrayList<>(playerFavorites.getOrDefault(uuid, Set.of()));
        File file = new File(playerDataFolder, uuid + ".yml");

        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("active-skin", activeId);
        cfg.set("favorites", favs);
        try {
            cfg.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Chyba při ukládání playerdata pro " + uuid + ": " + e.getMessage());
        }
    }

    public void saveAllSync() {
        saveSkinsSync();
        for (Player player : Bukkit.getOnlinePlayers()) {
            savePlayerDataSync(player.getUniqueId());
        }
    }

    public boolean isFavorite(UUID uuid, String skinId) {
        return playerFavorites.getOrDefault(uuid, Set.of()).contains(skinId.toLowerCase(Locale.ROOT));
    }

    public boolean toggleFavorite(UUID uuid, String skinId) {
        String key = skinId.toLowerCase(Locale.ROOT);
        Set<String> set = playerFavorites.computeIfAbsent(uuid, k -> ConcurrentHashMap.newKeySet());
        boolean added;
        if (set.contains(key)) {
            set.remove(key);
            added = false;
        } else {
            set.add(key);
            added = true;
        }
        savePlayerDataAsync(uuid);
        return added;
    }

    public List<SkinData> getFavoriteSkins(UUID uuid) {
        Set<String> ids = playerFavorites.getOrDefault(uuid, Set.of());
        List<SkinData> result = new ArrayList<>();
        for (String id : ids) {
            SkinData data = getSkin(id);
            if (data != null) {
                result.add(data);
            }
        }
        return result;
    }

    public boolean checkOrStartDeleteConfirmation(UUID uuid, String skinId) {
        String key = skinId.toLowerCase(Locale.ROOT);
        PendingDelete existing = pendingDeletes.get(uuid);
        long now = System.currentTimeMillis();

        if (existing != null && existing.skinId.equals(key) && now <= existing.expiresAt) {
            pendingDeletes.remove(uuid);
            return true;
        }

        pendingDeletes.put(uuid, new PendingDelete(key, now + 5000L));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            PendingDelete current = pendingDeletes.get(uuid);
            if (current != null && current.skinId.equals(key) && System.currentTimeMillis() >= current.expiresAt) {
                pendingDeletes.remove(uuid);
                Player p = Bukkit.getPlayer(uuid);
                if (p != null && p.isOnline()) {
                    String prefix = plugin.getConfig().getString("messages.prefix", "");
                    String msg = plugin.getConfig().getString("messages.delete-expired", "")
                            .replace("%skin%", skinId);
                    p.sendMessage(TextUtil.parse(prefix + msg));
                }
            }
        }, 102L);
        return false;
    }

    public void setPendingRename(UUID uuid, String skinId) {
        pendingRenames.put(uuid, skinId.toLowerCase(Locale.ROOT));
    }

    public String consumePendingRename(UUID uuid) {
        return pendingRenames.remove(uuid);
    }

    public boolean hasPendingRename(UUID uuid) {
        return pendingRenames.containsKey(uuid);
    }

    private record PendingDelete(String skinId, long expiresAt) {
    }
}
