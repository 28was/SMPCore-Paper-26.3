package dev.smpcore;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Teleport with a stand-still warm-up (config: teleport-delay-seconds). */
public final class Teleports {
    private static final Set<UUID> PENDING = ConcurrentHashMap.newKeySet();

    private Teleports() {}

    public static void start(SMPCore pl, Player p, Location dest, String label) {
        int secs = pl.getConfig().getInt("teleport-delay-seconds", 3);
        if (secs <= 0) {
            p.teleportAsync(dest);
            Util.ok(p, "Teleported to <white>" + label + "<green>.");
            return;
        }
        if (!PENDING.add(p.getUniqueId())) {
            Util.err(p, "You are already teleporting.");
            return;
        }
        final Location start = p.getLocation();
        new BukkitRunnable() {
            int left = secs;

            @Override
            public void run() {
                if (!p.isOnline()) {
                    PENDING.remove(p.getUniqueId());
                    cancel();
                    return;
                }
                Location now = p.getLocation();
                if (!now.getWorld().equals(start.getWorld()) || now.distanceSquared(start) > 1.0) {
                    PENDING.remove(p.getUniqueId());
                    cancel();
                    Util.err(p, "Teleport cancelled - you moved.");
                    return;
                }
                if (left <= 0) {
                    PENDING.remove(p.getUniqueId());
                    cancel();
                    p.teleportAsync(dest);
                    Util.ok(p, "Teleported to <white>" + label + "<green>.");
                    return;
                }
                p.sendActionBar(Util.c("<yellow>Teleporting to " + label + " in <white>" + left + "s<yellow> - don't move"));
                left--;
            }
        }.runTaskTimer(pl, 0L, 20L);
    }
}
