package dev.mimic;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

/** Все настройки из config.yml в одном месте. */
public final class Settings {

    public record VoiceMode(boolean whisper, float gain, float distance, int intervalMin, int intervalMax) {
        static VoiceMode load(ConfigurationSection s, VoiceMode def) {
            if (s == null) return def;
            int min = Math.max(0, s.getInt("interval-min", def.intervalMin));
            int max = Math.max(min, s.getInt("interval-max", def.intervalMax));
            return new VoiceMode(
                    s.getBoolean("whisper", def.whisper),
                    (float) s.getDouble("gain", def.gain),
                    (float) s.getDouble("distance", def.distance),
                    min, max);
        }
    }

    // spawn
    public final int intervalSeconds;
    public final double chance;
    public final List<String> worlds;
    public final boolean underground, surface;
    public final double surfaceMin, surfaceMax, undergroundMin, undergroundMax;
    public final int maxLifetimeTicks;
    public final int stareAttackTicks;
    public final double stareAngle;

    // footsteps
    public final int footstepInterval;
    public final double footstepBlocks;
    public final boolean mimicSteps;
    public final float mimicStepVolume;
    public final String deathMessage;
    public final String killerName;
    public final boolean freezeWhenWatched;
    public final double closeAttackDistance, sneakDistance, sneakSpeed;
    public final double freezeAngle;
    public final double footstepStart, footstepEnd;
    public final float footstepVolume;

    // mimic
    public final double health;
    public final boolean copyEquipment, showName;
    public final String disguise;
    public final boolean disguiseIncludeTarget, disguisePreferSpeakers;
    public final double jumpHeight;
    public final int lurkApproachTicks, watchApproachTicks;
    public final double playDistance, runAwaySpeed;
    public final int playActionMin, playActionMax;
    public final float angerPerHit, angerMax;
    public final boolean uniqueDisguise;
    public final boolean mixAllPlayers;
    public final double findDistance, findAngle, autoFindDistance;
    public final double leaveDistance, attackTriggerDistance;
    public final double baseSpeed, chaseMultiplier, attackMultiplier, giveUpDistance;
    public final double attackDamage, attackReach;
    public final boolean bypassArmor;
    public final int attackCooldown;

    // voice
    public final long memoryMillis;
    public final int maxPhrases;
    public final long silenceGapMs, minPhraseMs, maxPhraseMs;
    public final VoiceMode lurking, watching, approaching, playing, chasing, attacking;

    private Settings(FileConfiguration c) {
        intervalSeconds = Math.max(1, c.getInt("spawn.interval-seconds", 60));
        chance = c.getDouble("spawn.chance", 0.05);
        worlds = c.getStringList("spawn.worlds");
        underground = c.getBoolean("spawn.underground", true);
        surface = c.getBoolean("spawn.surface", true);
        surfaceMin = c.getDouble("spawn.surface-distance-min", 18);
        surfaceMax = Math.max(surfaceMin, c.getDouble("spawn.surface-distance-max", 30));
        undergroundMin = c.getDouble("spawn.underground-distance-min", 10);
        undergroundMax = Math.max(undergroundMin, c.getDouble("spawn.underground-distance-max", 22));
        maxLifetimeTicks = c.getInt("spawn.max-lifetime-seconds", 120) * 20;
        stareAttackTicks = Math.max(0, c.getInt("mimic.stare-attack-seconds", 60)) * 20;
        stareAngle = c.getDouble("mimic.stare-angle", 25);

        footstepBlocks = c.getDouble("footsteps.step-blocks", 1.0);
        footstepInterval = Math.max(1, c.getInt("footsteps.interval-ticks", 10));
        footstepStart = c.getDouble("footsteps.start-distance", 6.0);
        footstepEnd = c.getDouble("footsteps.end-distance", 1.0);
        mimicSteps = c.getBoolean("footsteps.mimic-steps", true);
        mimicStepVolume = (float) c.getDouble("footsteps.mimic-step-volume", 0.6);
        deathMessage = c.getString("mimic.death-message", "%player% был убит ???");
        killerName = c.getString("mimic.killer-name", "???");
        freezeWhenWatched = c.getBoolean("mimic.freeze-when-watched", true);
        closeAttackDistance = c.getDouble("mimic.close-attack-distance", 1.5);
        sneakDistance = c.getDouble("mimic.sneak-distance", 14);
        sneakSpeed = c.getDouble("mimic.sneak-speed-multiplier", 0.45);
        freezeAngle = c.getDouble("mimic.freeze-angle", 35);
        footstepVolume = (float) c.getDouble("footsteps.volume", 1.0);

        health = Math.max(1, c.getDouble("mimic.health", 40));
        copyEquipment = c.getBoolean("mimic.copy-equipment", true);
        showName = c.getBoolean("mimic.show-name", false);
        disguise = c.getString("mimic.disguise", "random").toLowerCase();
        disguiseIncludeTarget = c.getBoolean("mimic.disguise-include-target", true);
        disguisePreferSpeakers = c.getBoolean("mimic.disguise-prefer-speakers", true);
        jumpHeight = Math.max(0.5, c.getDouble("mimic.jump-height", 1.5));
        mixAllPlayers = c.getBoolean("voice.mix-all-players", false);
        lurkApproachTicks = Math.max(0, c.getInt("mimic.approach-if-not-found-seconds", 60)) * 20;
        watchApproachTicks = Math.max(0, c.getInt("mimic.approach-if-ignored-seconds", 60)) * 20;
        playDistance = c.getDouble("mimic.play-distance", 5.0);
        runAwaySpeed = c.getDouble("mimic.run-away-blocks-per-second", 3.5);
        playActionMin = Math.max(1, c.getInt("mimic.play-action-min-ticks", 8));
        playActionMax = Math.max(playActionMin, c.getInt("mimic.play-action-max-ticks", 30));
        angerPerHit = (float) c.getDouble("voice.louder-per-hit", 0.5);
        angerMax = (float) c.getDouble("voice.louder-max", 2.0);
        uniqueDisguise = c.getBoolean("mimic.unique-disguise", true);
        findDistance = c.getDouble("mimic.find-distance", 40);
        findAngle = c.getDouble("mimic.find-angle", 30);
        autoFindDistance = c.getDouble("mimic.auto-find-distance", 6);
        leaveDistance = c.getDouble("mimic.leave-distance", 5);
        attackTriggerDistance = c.getDouble("mimic.attack-trigger-distance", 2);
        baseSpeed = c.getDouble("mimic.base-speed", 0.2);
        chaseMultiplier = c.getDouble("mimic.chase-speed-multiplier", 1.4);
        attackMultiplier = c.getDouble("mimic.attack-speed-multiplier", 1.6);
        giveUpDistance = c.getDouble("mimic.give-up-distance", 64);
        attackDamage = c.getDouble("mimic.attack-damage", 6.0);
        bypassArmor = c.getBoolean("mimic.bypass-armor", true);
        attackReach = c.getDouble("mimic.attack-reach", 2.3);
        attackCooldown = Math.max(1, c.getInt("mimic.attack-cooldown-ticks", 20));

        memoryMillis = c.getLong("voice.memory-minutes", 60) * 60_000L;
        maxPhrases = Math.max(1, c.getInt("voice.max-phrases-per-player", 300));
        silenceGapMs = c.getLong("voice.silence-gap-ms", 450);
        minPhraseMs = c.getLong("voice.min-phrase-ms", 400);
        maxPhraseMs = c.getLong("voice.max-phrase-ms", 6000);
        lurking = VoiceMode.load(c.getConfigurationSection("voice.lurking"), new VoiceMode(true, 0.8f, 14, 8, 16));
        watching = VoiceMode.load(c.getConfigurationSection("voice.watching"), new VoiceMode(false, 1.0f, 24, 3, 7));
        approaching = VoiceMode.load(c.getConfigurationSection("voice.approaching"), new VoiceMode(false, 0.9f, 20, 4, 9));
        playing = VoiceMode.load(c.getConfigurationSection("voice.playing"), new VoiceMode(false, 1.0f, 24, 3, 8));
        chasing = VoiceMode.load(c.getConfigurationSection("voice.chasing"), new VoiceMode(false, 1.8f, 40, 1, 4));
        attacking = VoiceMode.load(c.getConfigurationSection("voice.attacking"), new VoiceMode(false, 2.2f, 48, 1, 3));
    }

    public static Settings load(FileConfiguration c) {
        return new Settings(c);
    }

    public VoiceMode voiceFor(Mimic.State state) {
        return switch (state) {
            case LURKING -> lurking;
            case WATCHING -> watching;
            case APPROACHING -> approaching;
            case PLAYING -> playing;
            case CHASING -> chasing;
            case ATTACKING -> attacking;
        };
    }
}
