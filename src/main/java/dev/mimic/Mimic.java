package dev.mimic;

import com.destroystokyo.paper.profile.PlayerProfile;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Husk;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.block.Block;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Один мимик.
 * <p>
 * Тело — {@link Mannequin} (сущность-игрок с настоящим скином).
 * Ноги — невидимый беззвучный {@link Husk} без ИИ, которого двигает навигация Paper;
 * тело каждый тик переносится на его место и смотрит на игрока.
 */
public final class Mimic {

    public enum State { LURKING, WATCHING, CHASING, ATTACKING }

    private final MimicPlugin plugin;
    private static final String HIDDEN_TEAM = "mimic_hidden";

    private final UUID targetId;
    /** Чей облик и голос копирует мимик (случайный игрок). */
    private final UUID disguiseId;
    private final String disguiseName;
    private final double jumpVelocity;
    private Location lastPos;
    private int stuckTicks;
    private int lastJumpTick = -100;
    private List<byte[]> lastPhrase;
    private final Mannequin body;
    private final Husk driver;
    private BukkitTask task;

    private State state = State.LURKING;
    private int ticks;
    private double closest = Double.MAX_VALUE;
    private int lastAttackTick = -1000;
    private int nextPhraseTick = 40;
    private VoiceBridge.Speaker speaker;
    private boolean dead;

    private Mimic(MimicPlugin plugin, Player target, Player disguise, Mannequin body, Husk driver) {
        this.plugin = plugin;
        this.targetId = target.getUniqueId();
        this.disguiseId = disguise.getUniqueId();
        this.disguiseName = disguise.getName();
        this.jumpVelocity = velocityForHeight(plugin.settings().jumpHeight);
        this.body = body;
        this.driver = driver;
    }

    public static Mimic spawn(MimicPlugin plugin, Player target, Player disguise, Location loc, PlayerProfile profile) {
        Settings s = plugin.settings();
        World world = loc.getWorld();
        NamespacedKey key = plugin.key();

        Husk driver = world.spawn(loc, Husk.class, false, h -> {
            h.setInvisible(true);
            h.setSilent(true);
            h.setPersistent(false);
            h.setRemoveWhenFarAway(false);
            h.setAdult();
            h.setCanPickupItems(false);
            h.setCollidable(false);
            h.getEquipment().clear();
            AttributeInstance speed = h.getAttribute(Attribute.MOVEMENT_SPEED);
            if (speed != null) speed.setBaseValue(s.baseSpeed);
            // обычные прыжки навигации — тоже на заданную высоту
            AttributeInstance jump = h.getAttribute(Attribute.JUMP_STRENGTH);
            if (jump != null) jump.setBaseValue(velocityForHeight(s.jumpHeight));
            h.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        });
        // ИИ ваниллы не нужен — только навигация
        Bukkit.getMobGoals().removeAllGoals(driver);
        driver.getEquipment().clear();
        driver.setTarget(null);

        Mannequin body = world.spawn(loc, Mannequin.class, m -> {
            m.setProfile(ResolvableProfile.resolvableProfile(profile));
            m.setDescription(null); // убираем подпись «NPC»
            if (s.showName) {
                m.customName(Component.text(disguise.getName()));
                m.setCustomNameVisible(true);
            } else {
                m.customName(null);
                m.setCustomNameVisible(false);
            }
            m.setPersistent(false);
            m.setRemoveWhenFarAway(false);
            m.setGravity(false);
            m.setImmovable(true);
            AttributeInstance hp = m.getAttribute(Attribute.MAX_HEALTH);
            if (hp != null) hp.setBaseValue(s.health);
            m.setHealth(s.health);
            if (s.copyEquipment) copyEquipment(disguise, m.getEquipment());
            m.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        });

        if (!s.showName) hideNameTag(body);

        Mimic mimic = new Mimic(plugin, target, disguise, body, driver);
        mimic.task = Bukkit.getScheduler().runTaskTimer(plugin, mimic::tick, 1L, 1L);
        return mimic;
    }

    /** Ник над головой скрывается командой с nametag-visibility = never. */
    private static void hideNameTag(Entity e) {
        try {
            Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
            Team team = sb.getTeam(HIDDEN_TEAM);
            if (team == null) team = sb.registerNewTeam(HIDDEN_TEAM);
            team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
            team.addEntity(e);
        } catch (Throwable ignored) {
        }
    }

    private static void unhideNameTag(Entity e) {
        try {
            Team team = Bukkit.getScoreboardManager().getMainScoreboard().getTeam(HIDDEN_TEAM);
            if (team != null) team.removeEntity(e);
        } catch (Throwable ignored) {
        }
    }

    /** Начальная вертикальная скорость, при которой прыжок достигает нужной высоты (физика ваниллы). */
    static double velocityForHeight(double height) {
        double lo = 0.0, hi = 2.0;
        for (int i = 0; i < 40; i++) {
            double mid = (lo + hi) / 2;
            if (peak(mid) < height) lo = mid; else hi = mid;
        }
        return hi + 0.005; // небольшой запас, чтобы точно перепрыгнуть
    }

    private static double peak(double v) {
        double y = 0, max = 0;
        for (int i = 0; i < 60 && v > 0; i++) {
            y += v;
            max = Math.max(max, y);
            v = (v - 0.08) * 0.98;
        }
        return max;
    }

    private static void copyEquipment(Player from, EntityEquipment to) {
        if (to == null) return;
        EntityEquipment src = from.getEquipment();
        to.setHelmet(clone(src.getHelmet()));
        to.setChestplate(clone(src.getChestplate()));
        to.setLeggings(clone(src.getLeggings()));
        to.setBoots(clone(src.getBoots()));
        to.setItemInMainHand(clone(src.getItemInMainHand()));
    }

    private static ItemStack clone(ItemStack item) {
        return item == null ? null : item.clone();
    }

    // ---------------------------------------------------------------- tick

    private void tick() {
        if (dead) return;
        ticks++;
        Settings s = plugin.settings();
        Player p = Bukkit.getPlayer(targetId);

        if (p == null || !p.isOnline() || p.isDead() || !body.isValid() || !driver.isValid()
                || p.getWorld() != driver.getWorld()) {
            despawn(true);
            return;
        }

        double dist = driver.getLocation().distance(p.getLocation());
        if (dist > s.giveUpDistance || (state == State.LURKING && ticks > s.maxLifetimeTicks)) {
            despawn(true);
            return;
        }

        switch (state) {
            case LURKING -> {
                stopMoving();
                if (isFoundBy(p, dist, s)) {
                    setState(State.WATCHING);
                    closest = dist;
                }
            }
            case WATCHING -> {
                // стоит на месте, смотрит и повторяет фразы
                stopMoving();
                closest = Math.min(closest, dist);
                if (dist - closest >= s.leaveDistance) {
                    setState(State.CHASING); // игрок уходит — идём следом, быстрее
                }
            }
            case CHASING -> {
                if (ticks % 5 == 0) driver.getPathfinder().moveTo(p, s.chaseMultiplier);
                handleJumps(p, s, s.chaseMultiplier);
                if (dist <= s.attackTriggerDistance) provoke();
            }
            case ATTACKING -> {
                if (ticks % 4 == 0) driver.getPathfinder().moveTo(p, s.attackMultiplier);
                handleJumps(p, s, s.attackMultiplier);
                if (dist <= s.attackReach && ticks - lastAttackTick >= s.attackCooldown) attack(p, s);
            }
        }

        syncBody(p);
        handleVoice(s);
    }

    // ---------------------------------------------------------------- jumping

    /**
     * Навигация ваниллы не строит путь через препятствия выше 1 блока (заборы, стены, уступы 1.5).
     * Если впереди такое препятствие (не выше jump-height), а над ним есть место, мимик прыгает сам.
     * Если он застрял или пути нет, то идёт к игроку напрямую и перепрыгивает, что может.
     */
    private void handleJumps(Player p, Settings s, double speedMul) {
        Location now = driver.getLocation();
        if (lastPos != null && lastPos.getWorld() == now.getWorld()
                && lastPos.distanceSquared(now) < 0.0025) stuckTicks++;
        else stuckTicks = 0;
        lastPos = now.clone();

        if (!driver.isOnGround() || ticks - lastJumpTick < 10) return;

        Vector dir = p.getLocation().toVector().subtract(now.toVector()).setY(0);
        if (dir.lengthSquared() < 1.0E-4) return;
        dir.normalize();

        boolean noPath = !driver.getPathfinder().hasPath();
        boolean stuck = stuckTicks >= 10;
        double obstacle = obstacleHeight(now, dir);
        boolean canJump = obstacle > 0.6 && obstacle <= s.jumpHeight + 0.01 && hasHeadroom(now, dir, obstacle);

        if (canJump && (noPath || stuck || obstacle > 1.01)) {
            double horizontal = Math.max(0.2, s.baseSpeed * speedMul * 1.3);
            driver.setVelocity(dir.clone().multiply(horizontal).setY(jumpVelocity));
            lastJumpTick = ticks;
            stuckTicks = 0;
        } else if (noPath || stuck) {
            // пути нет — шагаем прямо к игроку
            double horizontal = s.baseSpeed * speedMul * 0.9;
            Vector v = driver.getVelocity();
            driver.setVelocity(new Vector(dir.getX() * horizontal, v.getY(), dir.getZ() * horizontal));
        }
    }

    /** Высота препятствия прямо перед мимиком (относительно его ног), 0 — если свободно. */
    private double obstacleHeight(Location feet, Vector dir) {
        double best = 0;
        double baseY = feet.getY();
        for (double ahead : new double[]{0.6, 1.0}) {
            Location probe = feet.clone().add(dir.clone().multiply(ahead));
            for (int dy = 0; dy <= 1; dy++) {
                Block b = probe.getBlock().getRelative(0, dy, 0);
                if (b.isPassable()) continue;
                for (BoundingBox box : b.getCollisionShape().getBoundingBoxes()) {
                    double top = b.getY() + box.getMaxY() - baseY;
                    if (top > best) best = top;
                }
            }
            if (best > 0) break;
        }
        return best;
    }

    /** Над препятствием и над головой мимика хватает места для тела. */
    private boolean hasHeadroom(Location feet, Vector dir, double obstacle) {
        Location probe = feet.clone().add(dir.clone().multiply(1.0));
        double landY = feet.getY() + obstacle;
        for (double y = landY + 0.1; y < landY + 1.9; y += 0.5) {
            Location l = probe.clone();
            l.setY(y);
            if (!l.getBlock().isPassable()) return false;
        }
        for (int dy = 2; dy <= 3; dy++) {
            if (!feet.getBlock().getRelative(0, dy, 0).isPassable()) return false;
        }
        return true;
    }

    private boolean isFoundBy(Player p, double dist, Settings s) {
        if (dist <= s.autoFindDistance) return true;
        if (dist > s.findDistance) return false;
        Location eye = p.getEyeLocation();
        Vector toMimic = body.getLocation().add(0, 1.0, 0).toVector().subtract(eye.toVector());
        if (toMimic.lengthSquared() < 1.0E-4) return true;
        double angle = Math.toDegrees(eye.getDirection().angle(toMimic));
        return angle <= s.findAngle && p.hasLineOfSight(body);
    }

    private void stopMoving() {
        driver.getPathfinder().stopPathfinding();
    }

    /** Тело всегда стоит там, где «ноги», и смотрит игроку в глаза. */
    private void syncBody(Player p) {
        Location loc = driver.getLocation();
        Vector look = p.getEyeLocation().toVector().subtract(loc.toVector().add(new Vector(0, 1.62, 0)));
        if (look.lengthSquared() > 1.0E-4) loc.setDirection(look);
        body.teleport(loc);
        body.setBodyYaw(loc.getYaw());
    }

    private void setState(State newState) {
        if (state == newState) return;
        state = newState;
        if (newState == State.ATTACKING || newState == State.WATCHING) {
            // сразу заговорить в новом режиме (громче при атаке)
            if (speaker != null && newState == State.ATTACKING) speaker.stop();
            nextPhraseTick = ticks + (newState == State.ATTACKING ? 0 : 10);
        }
    }

    /** Мимик набрасывается на игрока. */
    public void provoke() {
        if (dead || state == State.ATTACKING) return;
        setState(State.ATTACKING);
        Player p = Bukkit.getPlayer(targetId);
        if (p != null && driver.isOnGround()) {
            Vector leap = p.getLocation().toVector().subtract(driver.getLocation().toVector()).setY(0);
            if (leap.lengthSquared() > 1.0E-4) {
                driver.setVelocity(leap.normalize().multiply(0.7).setY(0.35));
            }
        }
    }

    private void attack(Player p, Settings s) {
        lastAttackTick = ticks;
        body.swingMainHand();
        GameMode gm = p.getGameMode();
        if (gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR || p.isInvulnerable()) return;

        double dmg = s.attackDamage;
        DamageSource source = DamageSource.builder(DamageType.MOB_ATTACK)
                .withCausingEntity(body)
                .withDirectEntity(body)
                .build();

        if (s.bypassArmor) {
            if (p.getHealth() - dmg <= 0.0) {
                p.damage(1000.0, source); // смертельный удар (тотем всё ещё спасает)
            } else {
                p.setHealth(p.getHealth() - dmg);
                p.playHurtAnimation(body.getLocation().getYaw());
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_HURT, SoundCategory.PLAYERS, 1f, 1f);
            }
        } else {
            p.damage(dmg, source);
        }

        Vector kb = p.getLocation().toVector().subtract(driver.getLocation().toVector()).setY(0);
        if (kb.lengthSquared() > 1.0E-4) {
            p.setVelocity(p.getVelocity().add(kb.normalize().multiply(0.45).setY(0.3)));
        }
    }

    // ---------------------------------------------------------------- voice

    private void handleVoice(Settings s) {
        VoiceBridge voice = plugin.voice();
        if (!voice.ready()) return;
        if (speaker == null) {
            speaker = voice.createSpeaker(body);
            if (speaker == null) return;
        }
        if (ticks < nextPhraseTick || speaker.isPlaying()) return;

        Settings.VoiceMode mode = s.voiceFor(state);
        List<byte[]> phrase = s.mixAllPlayers
                ? plugin.phrases().randomAny(lastPhrase)
                : plugin.phrases().random(disguiseId, lastPhrase);
        if (phrase == null) {
            nextPhraseTick = ticks + 100; // игрок ещё ничего не сказал
            return;
        }
        lastPhrase = phrase;
        speaker.play(phrase, mode);
        int phraseTicks = (int) Math.ceil(phrase.size() / 2.5); // кадр = 20 мс, тик = 50 мс
        int pause = ThreadLocalRandom.current().nextInt(mode.intervalMin(), mode.intervalMax() + 1) * 20;
        nextPhraseTick = ticks + phraseTicks + pause;
    }

    // ---------------------------------------------------------------- lifecycle

    public void despawn(boolean effect) {
        if (dead) return;
        dead = true;
        if (task != null) task.cancel();
        if (speaker != null) speaker.stop();
        if (effect && body.isValid()) {
            Location l = body.getLocation().add(0, 1, 0);
            l.getWorld().spawnParticle(Particle.LARGE_SMOKE, l, 20, 0.3, 0.6, 0.3, 0.01);
        }
        unhideNameTag(body);
        if (body.isValid()) body.remove();
        if (driver.isValid()) driver.remove();
        plugin.manager().unregister(this);
    }

    /** Тело убито игроком. */
    public void onBodyDeath() {
        if (dead) return;
        dead = true;
        if (task != null) task.cancel();
        if (speaker != null) speaker.stop();
        unhideNameTag(body);
        if (driver.isValid()) driver.remove();
        plugin.manager().unregister(this);
    }

    public boolean isBody(Entity e) { return e.getUniqueId().equals(body.getUniqueId()); }
    public boolean isDriver(Entity e) { return e.getUniqueId().equals(driver.getUniqueId()); }
    public Mannequin body() { return body; }
    public Husk driver() { return driver; }
    public UUID targetId() { return targetId; }
    public UUID disguiseId() { return disguiseId; }
    public String disguiseName() { return disguiseName; }
    public State state() { return state; }
}
