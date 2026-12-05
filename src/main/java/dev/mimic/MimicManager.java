package dev.mimic;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class MimicManager {

    private final MimicPlugin plugin;
    private final Map<UUID, Mimic> byTarget = new HashMap<>();
    private final Map<UUID, Mimic> byEntity = new HashMap<>();
    private final Set<UUID> pending = new HashSet<>();
    /** Когда мимик последний раз бил игрока — для сообщения о смерти. */
    private final Map<UUID, Long> lastHit = new HashMap<>();
    private BukkitTask spawnTask;

    public MimicManager(MimicPlugin plugin) {
        this.plugin = plugin;
    }

    public void restartTimer() {
        if (spawnTask != null) spawnTask.cancel();
        long period = plugin.settings().intervalSeconds * 20L;
        spawnTask = Bukkit.getScheduler().runTaskTimer(plugin, this::rollSpawns, period, period);
    }

    /** Каждую минуту: для каждого игрока шанс 5%. */
    private void rollSpawns() {
        Settings s = plugin.settings();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!eligible(p, s)) continue;
            if (ThreadLocalRandom.current().nextDouble() < s.chance) {
                trySpawn(p, null);
            }
        }
    }

    private boolean eligible(Player p, Settings s) {
        if (p.isDead() || p.hasPermission("mimic.exempt")) return false;
        if (p.getGameMode() != GameMode.SURVIVAL && p.getGameMode() != GameMode.ADVENTURE) return false;
        if (byTarget.containsKey(p.getUniqueId()) || pending.contains(p.getUniqueId())) return false;
        World w = p.getWorld();
        if (s.worlds.isEmpty()) return w.getEnvironment() == World.Environment.NORMAL;
        return s.worlds.contains(w.getName());
    }

    public boolean trySpawn(Player p, CommandSender feedback) {
        return trySpawn(p, null, feedback);
    }

    /** @param forcedDisguise чей облик принять (null — выбрать случайно) */
    public boolean trySpawn(Player p, Player forcedDisguise, CommandSender feedback) {
        UUID id = p.getUniqueId();
        if (byTarget.containsKey(id) || pending.contains(id)) {
            if (feedback != null) feedback.sendMessage("§cУ игрока уже есть мимик.");
            return false;
        }
        Location loc = SpawnFinder.find(p, plugin.settings());
        if (loc == null) {
            if (feedback != null) feedback.sendMessage("§cНе найдено подходящее место рядом с игроком.");
            return false;
        }
        Player disguise = forcedDisguise != null ? forcedDisguise : pickDisguise(p, plugin.settings());
        UUID disguiseId = disguise.getUniqueId();
        pending.add(id);
        plugin.skins().resolveProfile(disguise).whenComplete((profile, err) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    pending.remove(id);
                    if (err != null || profile == null) {
                        plugin.getLogger().warning("Не удалось получить скин " + p.getName());
                        return;
                    }
                    if (!p.isOnline() || byTarget.containsKey(id)) return;
                    Player d = Bukkit.getPlayer(disguiseId);
                    if (d == null) d = p; // игрок-образец успел выйти — снаряжение берём у цели
                    if (!loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) return;

                    Mimic m = Mimic.spawn(plugin, p, d, loc, profile);
                    byTarget.put(id, m);
                    byEntity.put(m.body().getUniqueId(), m);
                    byEntity.put(m.driver().getUniqueId(), m);
                    Footsteps.play(plugin, p);
                    if (feedback != null) {
                        feedback.sendMessage("§aМимик в облике " + m.disguiseName() + " появился возле " + p.getName() + " ("
                                + loc.getBlockX() + " " + loc.getBlockY() + " " + loc.getBlockZ() + ")");
                    }
                }));
        return true;
    }

    /** Выбирает, чей облик и голос примет мимик. */
    private Player pickDisguise(Player target, Settings s) {
        if (!s.disguise.equals("random")) return target;
        List<Player> pool = new ArrayList<>();
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (!s.disguiseIncludeTarget && o.equals(target)) continue;
            if (o.hasPermission("mimic.exempt")) continue;
            pool.add(o);
        }
        // разным игрокам — разные мимики: облики, которые уже заняты, не повторяем (если есть из кого выбрать)
        if (s.uniqueDisguise) {
            Set<UUID> taken = new HashSet<>();
            for (Mimic m : byTarget.values()) taken.add(m.disguiseId());
            List<Player> free = new ArrayList<>(pool);
            free.removeIf(o -> taken.contains(o.getUniqueId()));
            if (!free.isEmpty()) pool = free;
        }
        if (s.disguisePreferSpeakers) {
            Set<UUID> speakers = plugin.phrases().speakers();
            List<Player> withVoice = new ArrayList<>(pool);
            withVoice.removeIf(o -> !speakers.contains(o.getUniqueId()));
            if (!withVoice.isEmpty()) pool = withVoice;
        }
        if (pool.isEmpty()) return target;
        return pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
    }

    void markHit(Player p) {
        lastHit.put(p.getUniqueId(), System.currentTimeMillis());
    }

    /** Игрок умер от мимика (удар был не больше 5 секунд назад). */
    public boolean killedByMimic(Player p) {
        Long t = lastHit.remove(p.getUniqueId());
        return t != null && System.currentTimeMillis() - t <= 5000;
    }

    public Mimic byEntity(Entity e) {
        return byEntity.get(e.getUniqueId());
    }

    public Mimic byTarget(UUID player) {
        return byTarget.get(player);
    }

    void unregister(Mimic m) {
        byTarget.remove(m.targetId(), m);
        byEntity.remove(m.body().getUniqueId());
        byEntity.remove(m.driver().getUniqueId());
    }

    public int removeAll() {
        List<Mimic> all = new ArrayList<>(byTarget.values());
        all.forEach(m -> m.despawn(false));
        return all.size();
    }

    /** Убирает остатки после крэша/перезагрузки. */
    public void cleanupLeftovers() {
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (e.getPersistentDataContainer().has(plugin.key(), PersistentDataType.BYTE)) e.remove();
            }
        }
    }
}
