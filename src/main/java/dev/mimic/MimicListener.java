package dev.mimic;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerQuitEvent;

public final class MimicListener implements Listener {

    private final MimicPlugin plugin;

    public MimicListener(MimicPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        Mimic m = plugin.manager().byEntity(e.getEntity());
        if (m == null) return;

        Player attacker = e instanceof EntityDamageByEntityEvent byEntity ? asPlayer(byEntity.getDamager()) : null;

        if (m.isDriver(e.getEntity())) {
            // «ноги» неуязвимы; удар по ним переносим на тело
            e.setCancelled(true);
            if (attacker != null) m.body().damage(e.getDamage(), attacker);
            return;
        }

        // тело: урон от окружения (падение, удушье, огонь) игнорируем
        if (attacker == null) {
            EntityDamageEvent.DamageCause cause = e.getCause();
            if (cause != EntityDamageEvent.DamageCause.KILL && cause != EntityDamageEvent.DamageCause.VOID
                    && !(e instanceof EntityDamageByEntityEvent)) {
                e.setCancelled(true);
            }
            return;
        }
        // игрок ударил мимика — мимик набрасывается и повышает голос
        m.onHit();
    }

    private static Player asPlayer(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Player p) return p;
        return null;
    }

    @EventHandler
    public void onTarget(EntityTargetEvent e) {
        Mimic m = plugin.manager().byEntity(e.getEntity());
        if (m != null && m.isDriver(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler
    public void onCombust(EntityCombustEvent e) {
        if (plugin.manager().byEntity(e.getEntity()) != null) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        Mimic m = plugin.manager().byEntity(e.getEntity());
        if (m == null) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        if (m.isBody(e.getEntity())) m.onBodyDeath();
        else m.despawn(true);
    }

    /** Смерть от мимика: «<игрок> был убит ???» */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerDeath(org.bukkit.event.entity.PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (!plugin.manager().killedByMimic(p)) return;
        String msg = plugin.settings().deathMessage;
        if (msg == null || msg.isEmpty()) return;
        Component text = Component.text(msg.replace("%player%", p.getName()));
        e.deathMessage(text);
        try {
            e.deathScreenMessageOverride(text); // надпись на экране «Вы умерли»
        } catch (Throwable ignored) {
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Mimic m = plugin.manager().byTarget(e.getPlayer().getUniqueId());
        if (m != null) m.despawn(false);
    }
}
