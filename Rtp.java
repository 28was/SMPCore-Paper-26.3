package dev.smpcore;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.concurrent.ThreadLocalRandom;

/** Random teleport. /rtp = menu (warm-up), /rtpq = instant overworld. */
public final class Rtp {
    private Rtp() {}

    public static void go(SMPCore pl, Player p, World.Environment env, boolean instant) {
        World w = null;
        for (World x : Bukkit.getWorlds()) {
            if (x.getEnvironment() == env) { w = x; break; }
        }
        if (w == null) { Util.err(p, "That world isn't available on this server."); return; }
        Util.info(p, "Searching for a safe spot...");
        attempt(pl, p, w, 10, instant);
    }

    private static void attempt(SMPCore pl, Player p, World w, int tries, boolean instant) {
        if (!p.isOnline()) return;
        if (tries <= 0) { Util.err(p, "Couldn't find a safe spot. Try again."); return; }
        String key = switch (w.getEnvironment()) {
            case NETHER -> "nether";
            case THE_END -> "end";
            default -> "overworld";
        };
        int max = pl.getConfig().getInt("rtp.radius." + key, 5000);
        int min = Math.min(pl.getConfig().getInt("rtp.min-radius", 250), max / 2);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double ang = r.nextDouble() * Math.PI * 2;
        double dist = min + r.nextDouble() * (max - min);
        Location center = w.getWorldBorder().getCenter();
        final int x = (int) Math.round(center.getX() + Math.cos(ang) * dist);
        final int z = (int) Math.round(center.getZ() + Math.sin(ang) * dist);
        w.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk -> Bukkit.getScheduler().runTask(pl, () -> {
            Location l = safe(w, x, z);
            if (l == null) { attempt(pl, p, w, tries - 1, instant); return; }
            pl.zone.allowLeave(p);
            if (instant) {
                p.teleportAsync(l);
                Util.ok(p, "Teleported to a random location.");
            } else {
                Teleports.start(pl, p, l, "a random location");
            }
        }));
    }

    private static Location safe(World w, int x, int z) {
        if (!w.getWorldBorder().isInside(new Location(w, x, 64, z))) return null;
        int y;
        if (w.getEnvironment() == World.Environment.NETHER) {
            y = -1;
            for (int yy = 33; yy < 120; yy++) {
                Block ground = w.getBlockAt(x, yy, z);
                Block a = w.getBlockAt(x, yy + 1, z);
                Block b = w.getBlockAt(x, yy + 2, z);
                if (ground.getType().isSolid() && a.isPassable() && b.isPassable() && !a.isLiquid() && !b.isLiquid()) {
                    y = yy + 1;
                    break;
                }
            }
            if (y < 0) return null;
        } else {
            y = w.getHighestBlockYAt(x, z) + 1;
            if (y <= w.getMinHeight() + 1) return null;
        }
        Block under = w.getBlockAt(x, y - 1, z);
        Material m = under.getType();
        if (under.isLiquid() || !m.isSolid() || m == Material.MAGMA_BLOCK || m == Material.CACTUS || m == Material.FIRE) return null;
        return new Location(w, x + 0.5, y, z + 0.5);
    }
}
