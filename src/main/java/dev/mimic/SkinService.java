package dev.mimic;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Достаёт скин игрока через SkinsRestorer (если установлен), иначе берёт текстуры из профиля игрока.
 */
public final class SkinService {

    private final MimicPlugin plugin;
    private final SkinsRestorerHook hook;

    public SkinService(MimicPlugin plugin) {
        this.plugin = plugin;
        SkinsRestorerHook h = null;
        if (Bukkit.getPluginManager().isPluginEnabled("SkinsRestorer")) {
            try {
                h = new SkinsRestorerHook();
                plugin.getLogger().info("SkinsRestorer найден — скины берутся из него.");
            } catch (Throwable t) {
                plugin.getLogger().warning("Не удалось подключиться к SkinsRestorer API: " + t.getMessage());
            }
        } else {
            plugin.getLogger().warning("SkinsRestorer не найден — скин берётся из профиля игрока.");
        }
        this.hook = h;
    }

    public CompletableFuture<PlayerProfile> resolveProfile(Player player) {
        UUID id = player.getUniqueId();
        String name = player.getName();
        ProfileProperty fallback = player.getPlayerProfile().getProperties().stream()
                .filter(p -> p.getName().equals("textures"))
                .findFirst().orElse(null);

        if (hook == null) {
            return CompletableFuture.completedFuture(build(name, fallback));
        }
        // SkinsRestorer может ходить в сеть/БД — делаем это вне основного потока
        CompletableFuture<PlayerProfile> future = new CompletableFuture<>();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            ProfileProperty textures = fallback;
            try {
                Optional<ProfileProperty> fromSr = hook.textures(id, name);
                if (fromSr.isPresent()) textures = fromSr.get();
            } catch (Throwable t) {
                plugin.getLogger().warning("SkinsRestorer: " + t.getMessage());
            }
            future.complete(build(name, textures));
        });
        return future;
    }

    private static PlayerProfile build(String name, ProfileProperty textures) {
        PlayerProfile profile = Bukkit.createProfile(UUID.randomUUID(), name);
        if (textures != null) profile.setProperty(textures);
        return profile;
    }
}
