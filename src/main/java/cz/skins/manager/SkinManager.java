package cz.skins.manager;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public class SkinManager {

    private final SkinsPlugin plugin;
    private final File skinsFile;
    private final File playerDataFolder;
    private final HttpClient httpClient;

    private final Map<String, SkinData> skins = new LinkedHashMap<>();
    private final Map<String, ProfileProperty> signedPropertyCache = new ConcurrentHashMap<>();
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
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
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
        signedPropertyCache.clear();
        YamlConfiguration config = YamlConfiguration.loadConfiguration(skinsFile);
        ConfigurationSection section = config.getConfigurationSection("skins");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                String displayName = section.getString(key + ".display-name", key);
                String url = section.getString(key + ".url", "");
                String modelStr = section.getString(key + ".model", "CLASSIC");
                String value = section.getString(key + ".value", "");
                String signature = section.getString(key + ".signature", "");
                String permission = section.getString(key + ".permission", "");
                PlayerTextures.SkinModel model = "SLIM".equalsIgnoreCase(modelStr)
                        ? PlayerTextures.SkinModel.SLIM
                        : PlayerTextures.SkinModel.CLASSIC;
                SkinData data = new SkinData(key, displayName, url, model, value, signature, permission);
                skins.put(key.toLowerCase(Locale.ROOT), data);
                if (data.hasSignedTexture()) {
                    signedPropertyCache.put(key.toLowerCase(Locale.ROOT),
                            new ProfileProperty("textures", value, signature));
                }
            }
        }
    }

    public ProfileProperty getSignedProperty(SkinData skinData) {
        if (!skinData.hasSignedTexture()) {
            return null;
        }
        return signedPropertyCache.computeIfAbsent(skinData.getId().toLowerCase(Locale.ROOT),
                k -> new ProfileProperty("textures", skinData.getTextureValue(), skinData.getTextureSignature()));
    }

    public void saveSkinsAsync() {
        YamlConfiguration config = new YamlConfiguration();
        for (SkinData data : skins.values()) {
            String path = "skins." + data.getId();
            config.set(path + ".display-name", data.getDisplayName());
            config.set(path + ".url", data.getUrl());
            config.set(path + ".model", data.getModel().name());
            config.set(path + ".value", data.getTextureValue());
            config.set(path + ".signature", data.getTextureSignature());
            config.set(path + ".permission", data.getPermission() != null ? data.getPermission() : "");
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
            config.set(path + ".value", data.getTextureValue());
            config.set(path + ".signature", data.getTextureSignature());
            config.set(path + ".permission", data.getPermission() != null ? data.getPermission() : "");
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

    public boolean skinExists(String rawDisplayName) {
        String cleanId = sanitizeId(rawDisplayName);
        return skins.containsKey(cleanId);
    }

    public boolean canUseSkin(Player player, SkinData skinData) {
        if (player == null || skinData == null) return false;
        String perm = skinData.getPermission();
        if (perm == null || perm.isBlank()) {
            return true;
        }
        return player.hasPermission(perm);
    }

    private String sanitizeId(String rawDisplayName) {
        String cleanId = TextUtil.stripColors(rawDisplayName)
                .replaceAll("[^a-zA-Z0-9_-]", "_")
                .toLowerCase(Locale.ROOT);
        if (cleanId.isBlank()) {
            cleanId = "skin_" + (skins.size() + 1);
        }
        return cleanId;
    }

    public CompletableFuture<Boolean> addSkinAsync(String rawDisplayName, String urlString,
                                                   PlayerTextures.SkinModel model, String permission) {
        String cleanId = sanitizeId(rawDisplayName);
        if (skins.containsKey(cleanId)) {
            return CompletableFuture.completedFuture(false);
        }

        JsonObject body = new JsonObject();
        body.addProperty("url", urlString);
        body.addProperty("variant", model == PlayerTextures.SkinModel.SLIM ? "slim" : "classic");
        body.addProperty("visibility", 1);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://api.mineskin.org/generate/url"))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("User-Agent", "SkinsPaperPlugin/1.0")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();

        return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> {
                    if (response.statusCode() < 200 || response.statusCode() >= 300) {
                        plugin.getLogger().warning("MineSkin API vrátilo HTTP " + response.statusCode() + ": " + response.body());
                        return false;
                    }

                    JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
                    JsonObject dataObj = root.getAsJsonObject("data");
                    if (dataObj == null || !dataObj.has("texture")) {
                        return false;
                    }
                    JsonObject texObj = dataObj.getAsJsonObject("texture");
                    String value = texObj.get("value").getAsString();
                    String signature = texObj.get("signature").getAsString();

                    if (value == null || value.isBlank() || signature == null || signature.isBlank()) {
                        return false;
                    }

                    SkinData skinData = new SkinData(cleanId, rawDisplayName, urlString, model, value, signature, permission);
                    skins.put(cleanId, skinData);
                    signedPropertyCache.put(cleanId, new ProfileProperty("textures", value, signature));
                    saveSkinsSync();
                    return true;
                })
                .exceptionally(ex -> {
                    plugin.getLogger().warning("Chyba při komunikaci s MineSkin API: " + ex.getMessage());
                    return false;
                });
    }

    public boolean deleteSkin(String id) {
        String key = id.toLowerCase(Locale.ROOT);
        signedPropertyCache.remove(key);
        SkinData removed = skins.remove(key);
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
        ProfileProperty signedProp = getSignedProperty(skinData);
        if (signedProp == null) {
            plugin.getLogger().warning("Skin '" + skinData.getId() + "' nemá podepsanou texturu (value/signature). Přidej ho znovu přes /askin addskin!");
            return false;
        }

        PlayerProfile profile = player.getPlayerProfile();
        profile.removeProperty("textures");
        profile.setProperty(signedProp);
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
                return;
            } catch (Exception ignored) {
            }
        }

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.equals(player) && online.canSee(player)) {
                online.hidePlayer(plugin, player);
                online.showPlayer(plugin, player);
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
        Set<String> removedFavs = playerFavorites.remove(uuid);
        List<String> favs = removedFavs != null ? new ArrayList<>(removedFavs) : List.of();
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
