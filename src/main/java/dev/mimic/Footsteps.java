package dev.mimic;

import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.concurrent.ThreadLocalRandom;

/** Звук приближающихся шагов за спиной — слышит только сам игрок. */
public final class Footsteps {

    private Footsteps() {}

    public static void play(MimicPlugin plugin, Player player) {
        Settings s = plugin.settings();
        // шаги ровно через step-blocks (1 блок), как у обычного игрока
        double stepLen = Math.max(0.2, s.footstepBlocks);
        int count = Math.max(1, (int) Math.floor((s.footstepStart - s.footstepEnd) / stepLen) + 1);
        new BukkitRunnable() {
            int step = 0;

            @Override
            public void run() {
                if (!player.isOnline() || step >= count) {
                    cancel();
                    return;
                }
                double distance = Math.max(s.footstepEnd, s.footstepStart - step * stepLen);

                Location l = player.getLocation();
                Vector back = l.getDirection().setY(0);
                if (back.lengthSquared() < 1.0E-4) back = new Vector(0, 0, 1);
                back.normalize().multiply(-distance);
                // лёгкое смещение влево/вправо — как левая и правая нога
                Vector side = new Vector(-back.getZ(), 0, back.getX()).normalize().multiply(step % 2 == 0 ? 0.25 : -0.25);
                Location at = l.clone().add(back).add(side);

                player.playSound(at, stepSound(at), SoundCategory.HOSTILE, s.footstepVolume,
                        0.85f + ThreadLocalRandom.current().nextFloat() * 0.2f);
                step++;
            }
        }.runTaskTimer(plugin, 0L, s.footstepInterval);
    }

    /** Звук шага мимика для всех вокруг (сам мимик бесшумный). */
    public static void stepAt(Location at, float volume) {
        at.getWorld().playSound(at, stepSound(at), SoundCategory.HOSTILE, volume,
                0.85f + ThreadLocalRandom.current().nextFloat() * 0.2f);
    }

    private static Sound stepSound(Location at) {
        Block ground = at.getBlock().getRelative(0, -1, 0);
        if (ground.getType().isAir()) ground = at.getBlock();
        if (ground.getType().isAir()) return Sound.BLOCK_STONE_STEP;
        return ground.getBlockData().getSoundGroup().getStepSound();
    }
}
