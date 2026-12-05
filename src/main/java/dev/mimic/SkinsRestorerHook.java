package dev.mimic;

import com.destroystokyo.paper.profile.ProfileProperty;
import net.skinsrestorer.api.SkinsRestorer;
import net.skinsrestorer.api.SkinsRestorerProvider;
import net.skinsrestorer.api.property.SkinProperty;

import java.util.Optional;
import java.util.UUID;

/** Отдельный класс, чтобы плагин работал и без установленного SkinsRestorer. */
final class SkinsRestorerHook {

    private final SkinsRestorer api;

    SkinsRestorerHook() {
        this.api = SkinsRestorerProvider.get();
    }

    Optional<ProfileProperty> textures(UUID uuid, String name) throws Exception {
        Optional<SkinProperty> skin = api.getPlayerStorage().getSkinForPlayer(uuid, name);
        return skin.map(s -> new ProfileProperty("textures", s.getValue(), s.getSignature()));
    }
}
