package dev.smpcore;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Op-placed special blocks (get them with /specialblock give <type>):
 *  parkour-start / checkpoint / parkour-finish = pressure plates, spawn = teleports to /setspawn, afk = earns shards while you stand on it.
 */
public class SpecialBlocks implements Listener {
    public static final List<String> TYPES = List.of("parkour-start", "checkpoint", "parkour-finish", "spawn", "afk");

    private static final class Run {
        long start;
        Location checkpoint;
    }

    private final SMPCore pl;
    private final Store st;
    private final NamespacedKey typeKey;
    private final Map<UUID, Run> runs = new HashMap<>();
    private final Map<UUID, Integer> afk = new HashMap<>();
    private int ticks = 0;

    public SpecialBlocks(SMPCore pl) {
        this.pl = pl;
        this.st = pl.store;
        this.typeKey = new NamespacedKey(pl, "special_type");
    }

    public static Material materialOf(String type) {
        return switch (type) {
            case "parkour-start" -> Material.LIGHT_WEIGHTED_PRESSURE_PLATE;
            case "checkpoint" -> Material.STONE_PRESSURE_PLATE;
            case "parkour-finish" -> Material.HEAVY_WEIGHTED_PRESSURE_PLATE;
            case "spawn" -> Material.SEA_LANTERN;
            default -> Material.AMETHYST_BLOCK;
        };
    }

    private static String label(String type) { return Util.pretty(type.replace('-', '_')); }

    public ItemStack createItem(String type) {
        ItemStack it = new ItemStack(materialOf(type));
        it.editMeta(m -> {
            m.displayName(Util.c("<gold>" + label(type) + " block"));
            m.lore(List.of(Util.c("<gray>Operators only: place it where you want it."), Util.c("<gray>" + describe(type))));
            m.getPersistentDataContainer().set(typeKey, PersistentDataType.STRING, type);
        });
        return it;
    }

    private static String describe(String type) {
        return switch (type) {
            case "parkour-start" -> "Step on it to start the parkour timer.";
            case "checkpoint" -> "Saves your progress. /checkpoint returns you here.";
            case "parkour-finish" -> "Step on it to finish and get your time + reward.";
            case "spawn" -> "Step on it to teleport to spawn.";
            default -> "Stand on it to earn shards while AFK.";
        };
    }

    private String typeOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(typeKey, PersistentDataType.STRING);
    }

    private String key(Block b) { return Store.key(b.getWorld().getUID(), b.getX(), b.getY(), b.getZ()); }

    private void bar(Player p, String msg) {
        if (!st.get(p.getUniqueId()).flag(PlayerData.NO_ACTIONBAR)) p.sendActionBar(Util.c(msg));
    }

    private static String fmt(long ms) {
        return String.format("%d:%02d.%03d", ms / 60000, (ms / 1000) % 60, ms % 1000);
    }

    // ---------- placing / breaking ----------
    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        String t = typeOf(e.getItemInHand());
        if (t == null) return;
        Player p = e.getPlayer();
        if (!p.isOp()) { e.setCancelled(true); Util.err(p, "Only operators can place special blocks."); return; }
        st.specials.put(key(e.getBlockPlaced()), t);
        Util.ok(p, "Placed a <white>" + label(t) + "<green> block. Break it (as an op) to get the item back.");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        String t = st.specials.get(key(e.getBlock()));
        if (t == null) return;
        Player p = e.getPlayer();
        if (!p.isOp()) { e.setCancelled(true); return; }
        st.specials.remove(key(e.getBlock()));
        e.setDropItems(false);
        st.give(p, createItem(t));
        Util.info(p, "Special block removed - item returned.");
    }

    // ---------- parkour plates ----------
    @EventHandler(ignoreCancelled = true)
    public void onPlate(PlayerInteractEvent e) {
        if (e.getAction() != Action.PHYSICAL) return;
        Block b = e.getClickedBlock();
        if (b == null || st.specials.isEmpty()) return;
        String t = st.specials.get(key(b));
        if (t == null) return;
        if (b.getType() != materialOf(t)) { st.specials.remove(key(b)); return; }
        Player p = e.getPlayer();
        switch (t) {
            case "parkour-start" -> start(p, b);
            case "checkpoint" -> checkpoint(p, b);
            case "parkour-finish" -> finish(p);
            default -> { }
        }
    }

    private Location centre(Block b, Player p) {
        Location l = b.getLocation().add(0.5, 0.1, 0.5);
        l.setYaw(p.getLocation().getYaw());
        return l;
    }

    private void start(Player p, Block b) {
        Run r = runs.get(p.getUniqueId());
        if (r != null && System.currentTimeMillis() - r.start < 2000) return; // standing on the plate
        r = new Run();
        r.start = System.currentTimeMillis();
        r.checkpoint = centre(b, p);
        runs.put(p.getUniqueId(), r);
        Util.ok(p, "Parkour started! <gray>/checkpoint returns you to your last checkpoint.");
    }

    private void checkpoint(Player p, Block b) {
        Run r = runs.get(p.getUniqueId());
        if (r == null) { bar(p, "<yellow>Start the parkour first."); return; }
        if (r.checkpoint != null && r.checkpoint.getBlock().equals(b)) return;
        r.checkpoint = centre(b, p);
        Util.ok(p, "Checkpoint saved!");
    }

    private void finish(Player p) {
        Run r = runs.remove(p.getUniqueId());
        if (r == null) return;
        long ms = System.currentTimeMillis() - r.start;
        PlayerData d = st.get(p.getUniqueId());
        boolean best = d.parkourBest == 0 || ms < d.parkourBest;
        if (best) d.parkourBest = ms;
        double reward = pl.getConfig().getDouble("parkour.reward-money", 100);
        if (reward > 0) st.deposit(p.getUniqueId(), reward);
        Util.ok(p, "Parkour finished in <white>" + fmt(ms) + (best ? " <gold>(new personal best!)" : "") + "<green>"
                + (reward > 0 ? " Reward: " + Util.money(reward) + "." : ""));
    }

    public boolean teleportToCheckpoint(Player p) {
        Run r = runs.get(p.getUniqueId());
        if (r == null) return false;
        p.setFallDistance(0f);
        p.teleportAsync(r.checkpoint);
        return true;
    }

    public boolean quit(Player p) { return runs.remove(p.getUniqueId()) != null; }

    public String bestTime(PlayerData d) { return d.parkourBest == 0 ? "none yet" : fmt(d.parkourBest); }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (runs.isEmpty() || e.getTo() == null) return;
        Run r = runs.get(e.getPlayer().getUniqueId());
        if (r == null) return;
        if (e.getTo().getY() < r.checkpoint.getY() - pl.getConfig().getDouble("parkour.fall-distance", 12)) {
            e.getPlayer().setFallDistance(0f);
            e.getPlayer().teleportAsync(r.checkpoint);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        runs.remove(e.getPlayer().getUniqueId());
        afk.remove(e.getPlayer().getUniqueId());
    }

    // ---------- spawn pads + AFK blocks (runs every 10 ticks) ----------
    public void tick() {
        ticks++;
        boolean second = ticks % 2 == 0;
        long now = System.currentTimeMillis();
        int need = Math.max(1, pl.getConfig().getInt("afk.interval-seconds", 30));
        int amt = pl.getConfig().getInt("afk.shards", 1);
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            String t = null;
            if (!st.specials.isEmpty()) {
                Block under = p.getLocation().clone().subtract(0, 0.1, 0).getBlock();
                t = st.specials.get(key(under));
                if (t != null && under.getType() != materialOf(t)) { st.specials.remove(key(under)); t = null; }
            }
            if ("spawn".equals(t) && st.spawn != null) {
                p.teleportAsync(st.spawnLocation());
                continue;
            }
            if (!second) continue;
            if ("afk".equals(t)) {
                int secs = afk.merge(id, 1, Integer::sum);
                if (secs >= need) {
                    afk.put(id, 0);
                    st.get(id).shards += amt;
                    bar(p, "<aqua>+" + amt + " shard" + (amt == 1 ? "" : "s") + " <gray>(AFK block)");
                } else {
                    bar(p, "<aqua>AFK block <gray>- next shard in <white>" + (need - secs) + "s");
                }
            } else {
                afk.remove(id);
            }
            Run r = runs.get(id);
            if (r != null) bar(p, "<yellow>Parkour: <white>" + fmt(now - r.start) + " <gray>(/checkpoint)");
        }
    }
}
