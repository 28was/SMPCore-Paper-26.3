package dev.smpcore;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Spawn protection (set the centre with /setspawn, radius in config) plus the "leave lock":
 * players inside spawn can only leave with /rtp, /rtpq or by teleporting to someone (/tpa).
 */
public class SpawnZone implements Listener {
    private static final Set<String> BLOCKED_SPAWNS = Set.of("NATURAL", "CHUNK_GEN", "REINFORCEMENTS", "VILLAGE_INVASION",
            "TRAP", "NETHER_PORTAL", "PATROL", "RAID", "SPAWNER", "SILVERFISH_BLOCK", "SLIME_SPLIT");

    private final SMPCore pl;
    private final Store st;
    private String cachedSpawn;
    private Location center;
    private final Map<UUID, Long> allow = new ConcurrentHashMap<>();
    private final Map<UUID, Long> warned = new HashMap<>();

    public SpawnZone(SMPCore pl) {
        this.pl = pl;
        this.st = pl.store;
    }

    private boolean on() { return pl.getConfig().getBoolean("spawn-zone.enabled", true); }

    private Location center() {
        if (st.spawn == null) return null;
        if (!st.spawn.equals(cachedSpawn)) {
            cachedSpawn = st.spawn;
            center = Store.dec(st.spawn);
        }
        return center;
    }

    public boolean inside(Location l) {
        Location c = center();
        if (c == null || l == null || l.getWorld() == null || !l.getWorld().equals(c.getWorld())) return false;
        double r = pl.getConfig().getDouble("spawn-zone.radius", 50);
        double dx = l.getX() - c.getX();
        double dz = l.getZ() - c.getZ();
        return dx * dx + dz * dz <= r * r;
    }

    public boolean bypass(Player p) {
        return p.isOp() || p.hasPermission("smpcore.spawn.bypass") || st.get(p.getUniqueId()).rank.isStaff();
    }

    /** Call right before teleporting a player with /rtp or /tpa so the leave lock lets that teleport through. */
    public void allowLeave(Player p) { allow.put(p.getUniqueId(), System.currentTimeMillis() + 30_000L); }

    private boolean consumeAllowed(Player p) {
        Long until = allow.remove(p.getUniqueId());
        return until != null && until >= System.currentTimeMillis();
    }

    private void warn(Player p, String msg) {
        long now = System.currentTimeMillis();
        if (now - warned.getOrDefault(p.getUniqueId(), 0L) < 2000) return;
        warned.put(p.getUniqueId(), now);
        p.sendActionBar(Util.c(msg));
    }

    // ---------- protection ----------
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (!on() || bypass(e.getPlayer()) || !inside(e.getBlock().getLocation())) return;
        e.setCancelled(true);
        warn(e.getPlayer(), "<red>Spawn is protected.");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (!on() || bypass(e.getPlayer()) || !inside(e.getBlock().getLocation())) return;
        e.setCancelled(true);
        warn(e.getPlayer(), "<red>Spawn is protected.");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent e) {
        if (!on() || bypass(e.getPlayer()) || !inside(e.getBlock().getLocation())) return;
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        if (!on() || bypass(e.getPlayer()) || !inside(e.getBlock().getLocation())) return;
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!on() || !(e.getEntity() instanceof Player) || e.getCause() == EntityDamageEvent.DamageCause.VOID) return;
        if (inside(e.getEntity().getLocation())) e.setCancelled(true); // no damage and no PvP at spawn
    }

    @EventHandler(ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) {
        if (!on() || !(e.getEntity() instanceof Player p)) return;
        if (inside(p.getLocation())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMobSpawn(CreatureSpawnEvent e) {
        if (!on() || !BLOCKED_SPAWNS.contains(e.getSpawnReason().name())) return;
        if (inside(e.getLocation())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        if (!on()) return;
        e.blockList().removeIf(b -> inside(b.getLocation()));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTrample(PlayerInteractEvent e) {
        if (e.getAction() != Action.PHYSICAL || e.getClickedBlock() == null || !on()) return;
        Material m = e.getClickedBlock().getType();
        if ((m == Material.FARMLAND || m == Material.TURTLE_EGG) && inside(e.getClickedBlock().getLocation())) e.setCancelled(true);
    }

    // ---------- leave lock ----------
    private boolean lock() { return on() && pl.getConfig().getBoolean("spawn-zone.lock-leaving", true); }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location f = e.getFrom();
        Location t = e.getTo();
        if (t == null || (f.getBlockX() == t.getBlockX() && f.getBlockZ() == t.getBlockZ())) return;
        if (!lock()) return;
        Player p = e.getPlayer();
        if (bypass(p) || !inside(f) || inside(t)) return;
        e.setCancelled(true);
        warn(p, "<red>You can't walk out of spawn. <yellow>Use /rtp, /rtpq or /tpa to leave.");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (!lock()) return;
        Player p = e.getPlayer();
        if (bypass(p) || !inside(e.getFrom()) || e.getTo() == null || inside(e.getTo())) return;
        if (consumeAllowed(p)) return; // /rtp, /rtpq or teleporting to someone
        e.setCancelled(true);
        warn(p, "<red>You can only leave spawn with /rtp, /rtpq or by teleporting to someone (/tpa).");
    }
}
