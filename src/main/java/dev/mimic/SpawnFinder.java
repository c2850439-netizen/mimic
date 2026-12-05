package dev.mimic;

import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.concurrent.ThreadLocalRandom;

/** Ищет место появления: за спиной игрока, на поверхности или в пещере/шахте. */
public final class SpawnFinder {

    private SpawnFinder() {}

    public static boolean isUnderground(Player p) {
        Location l = p.getLocation();
        Block feet = l.getBlock();
        int top = l.getWorld().getHighestBlockYAt(l.getBlockX(), l.getBlockZ(), HeightMap.MOTION_BLOCKING_NO_LEAVES);
        return feet.getLightFromSky() < 6 && top > l.getBlockY() + 3;
    }

    public static Location find(Player p, Settings s) {
        boolean underground = isUnderground(p);
        if (underground && !s.underground) return null;
        if (!underground && !s.surface) return null;

        Location base = p.getLocation();
        World w = base.getWorld();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double min = underground ? s.undergroundMin : s.surfaceMin;
        double max = underground ? s.undergroundMax : s.surfaceMax;

        Location fallback = null;
        for (int i = 0; i < 60; i++) {
            // сектор за спиной игрока ±75°
            double yaw = Math.toRadians(base.getYaw() + 180 + r.nextDouble(-75, 75));
            double d = min + r.nextDouble() * (max - min);
            int x = (int) Math.floor(base.getX() - Math.sin(yaw) * d);
            int z = (int) Math.floor(base.getZ() + Math.cos(yaw) * d);
            if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;

            Location c = underground ? caveSpot(w, x, z, base.getBlockY()) : surfaceSpot(w, x, z, base.getBlockY());
            if (c == null) continue;
            if (!p.hasLineOfSight(c.clone().add(0, 1.6, 0))) return c; // вне поля зрения — идеально
            if (fallback == null) fallback = c;
        }
        return fallback;
    }

    private static Location surfaceSpot(World w, int x, int z, int playerY) {
        int y = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        if (Math.abs(y - playerY) > 20) return null;
        Block ground = w.getBlockAt(x, y, z);
        if (!standable(ground)) return null;
        return new Location(w, x + 0.5, y + 1, z + 0.5);
    }

    private static Location caveSpot(World w, int x, int z, int playerY) {
        for (int dy = 6; dy >= -8; dy--) {
            int y = playerY + dy;
            if (y <= w.getMinHeight() || y >= w.getMaxHeight() - 2) continue;
            Block ground = w.getBlockAt(x, y - 1, z);
            if (!standable(ground)) continue;
            Block feet = ground.getRelative(0, 1, 0);
            if (feet.getLightFromSky() >= 8) continue; // это не пещера
            return new Location(w, x + 0.5, y, z + 0.5);
        }
        return null;
    }

    private static boolean standable(Block ground) {
        if (!ground.getType().isSolid() || ground.isLiquid()) return false;
        Block feet = ground.getRelative(0, 1, 0);
        Block head = ground.getRelative(0, 2, 0);
        return feet.isPassable() && !feet.isLiquid() && head.isPassable() && !head.isLiquid();
    }
}
