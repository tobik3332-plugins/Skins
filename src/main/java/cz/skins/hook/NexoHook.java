package cz.skins.hook;

import com.nexomc.nexo.api.NexoItems;
import com.nexomc.nexo.items.ItemBuilder;
import cz.skins.SkinsPlugin;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Locale;

public class NexoHook {

    private final SkinsPlugin plugin;
    private boolean enabled;

    public NexoHook(SkinsPlugin plugin) {
        this.plugin = plugin;
        refresh();
    }

    public void refresh() {
        this.enabled = Bukkit.getPluginManager().isPluginEnabled("Nexo");
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Vytvori ItemStack bud z Nexo ("nexo-<id>") nebo ze standardniho Materialu.
     */
    public ItemStack createItem(String materialSpec) {
        if (materialSpec == null || materialSpec.isBlank()) {
            return new ItemStack(Material.STONE);
        }

        if (materialSpec.toLowerCase(Locale.ROOT).startsWith("nexo-")) {
            String nexoId = materialSpec.substring(5);
            if (!enabled) {
                plugin.getLogger().warning("Byl pozadovan Nexo item '" + nexoId + "', ale plugin Nexo neni aktivni!");
                return new ItemStack(Material.BARRIER);
            }
            try {
                ItemBuilder builder = NexoItems.itemFromId(nexoId);
                if (builder != null) {
                    ItemStack built = builder.build();
                    if (built != null) {
                        return built;
                    }
                }
                plugin.getLogger().warning("Nexo item s ID '" + nexoId + "' nebyl nalezen!");
            } catch (Throwable t) {
                plugin.getLogger().warning("Chyba pri nacitani Nexo itemu '" + nexoId + "': " + t.getMessage());
            }
            return new ItemStack(Material.BARRIER);
        }

        Material mat = Material.matchMaterial(materialSpec.toUpperCase(Locale.ROOT));
        return new ItemStack(mat != null ? mat : Material.STONE);
    }

    /**
     * Prehraje hraci bud Nexo zvuk ("nexo-<id>") nebo standardni Minecraft zvuk.
     */
    public void playSound(Player player, String soundSpec, float volume, float pitch) {
        if (player == null || soundSpec == null || soundSpec.isBlank()) {
            return;
        }

        try {
            if (soundSpec.toLowerCase(Locale.ROOT).startsWith("nexo-")) {
                String nexoSoundId = soundSpec.substring(5);
                // Nexo custom zvuky se v klientovi registruji v namespace "nexo:" (nebo primo s namespace, pokud je uveden)
                Key soundKey = nexoSoundId.contains(":")
                        ? Key.key(nexoSoundId.toLowerCase(Locale.ROOT))
                        : Key.key("nexo", nexoSoundId.toLowerCase(Locale.ROOT));
                Sound adventureSound = Sound.sound(soundKey, Sound.Source.MASTER, volume, pitch);
                player.playSound(adventureSound);
                return;
            }

            // Standardni zvuk (podporuje nazev z org.bukkit.Sound i namespaced key)
            try {
                org.bukkit.Sound bukkitSound = org.bukkit.Sound.valueOf(soundSpec.toUpperCase(Locale.ROOT));
                player.playSound(player.getLocation(), bukkitSound, volume, pitch);
            } catch (IllegalArgumentException ex) {
                String keyStr = soundSpec.toLowerCase(Locale.ROOT).replace('_', '.');
                Key key = keyStr.contains(":") ? Key.key(keyStr) : Key.key("minecraft", keyStr);
                player.playSound(Sound.sound(key, Sound.Source.MASTER, volume, pitch));
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("Nepodarilo se prehrat zvuk '" + soundSpec + "': " + t.getMessage());
        }
    }
}
