package dev.smpcore;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Donut-style spawners: they never spawn mobs. Every cycle they generate the mob's loot into a
 * storage you open with right-click. Same-type spawners stack. Silk Touch is needed to pick one up.
 */
public class SpawnerManager implements Listener {
    private record Loot(Material m, int min, int max) {}

    private final SMPCore pl;
    private final Store st;
    private final NamespacedKey typeKey;
    private final Map<String, List<Loot>> loot = new LinkedHashMap<>();

    public SpawnerManager(SMPCore pl) {
        this.pl = pl;
        this.st = pl.store;
        this.typeKey = new NamespacedKey(pl, "spawner_type");
    }

    public void reloadLoot() {
        loot.clear();
        var sec = pl.getConfig().getConfigurationSection("spawners.loot");
        if (sec == null) return;
        for (String type : sec.getKeys(false)) {
            List<Loot> list = new ArrayList<>();
            for (String line : sec.getStringList(type)) {
                String[] p = line.trim().split("\\s+");
                Material m = Material.matchMaterial(p[0]);
                if (m == null) { pl.getLogger().warning("Unknown loot material in config: " + p[0]); continue; }
                try {
                    int min = p.length > 1 ? Integer.parseInt(p[1]) : 1;
                    int max = p.length > 2 ? Integer.parseInt(p[2]) : min;
                    list.add(new Loot(m, Math.max(0, Math.min(min, max)), Math.max(min, max)));
                } catch (NumberFormatException ex) {
                    pl.getLogger().warning("Bad loot line: " + line);
                }
            }
            loot.put(type.toUpperCase(Locale.ROOT), list);
        }
    }

    public Set<String> types() { return loot.keySet(); }

    public boolean isValid(String type) { return loot.containsKey(type) && entityType(type) != null; }

    public EntityType entityType(String id) {
        return Registry.ENTITY_TYPE.get(NamespacedKey.minecraft(id.toLowerCase(Locale.ROOT)));
    }

    public ItemStack createItem(String type, int amount) {
        ItemStack it = new ItemStack(Material.SPAWNER, amount);
        it.editMeta(m -> {
            m.displayName(Util.c("<yellow>" + Util.pretty(type) + " Spawner"));
            m.lore(List.of(Util.c("<gray>Place it to start generating loot."), Util.c("<gray>Right-click to open the storage."),
                    Util.c("<gray>Stack by right-clicking with the same type.")));
            m.getPersistentDataContainer().set(typeKey, PersistentDataType.STRING, type);
        });
        return it;
    }

    public String typeOf(ItemStack it) {
        if (it == null || it.getType() != Material.SPAWNER || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(typeKey, PersistentDataType.STRING);
    }

    private String key(Block b) { return Store.key(b.getWorld().getUID(), b.getX(), b.getY(), b.getZ()); }

    private void configureBlock(Block b, String type) {
        if (b.getState() instanceof CreatureSpawner cs) {
            try {
                EntityType et = entityType(type);
                if (et != null) cs.setSpawnedType(et);
            } catch (Exception ignored) { }
            cs.setRequiredPlayerRange(0); // 0 = vanilla spawning never activates
            cs.update();
        }
    }

    /** Places a tracked spawner block (used by /spawnstash). */
    public boolean placeTracked(Block b, String type, UUID owner) {
        if (!isValid(type)) return false;
        b.setType(Material.SPAWNER);
        Store.SpawnerData sd = new Store.SpawnerData();
        sd.world = b.getWorld().getUID();
        sd.x = b.getX();
        sd.y = b.getY();
        sd.z = b.getZ();
        sd.type = type;
        sd.owner = owner;
        st.spawners.put(sd.key(), sd);
        configureBlock(b, type);
        return true;
    }

    // ---------- loot generation ----------
    public void tick() {
        int perCycle = Math.max(1, pl.getConfig().getInt("spawners.mobs-per-cycle", 2));
        long cap = pl.getConfig().getLong("spawners.capacity-per-spawner", 5000);
        Iterator<Store.SpawnerData> it = st.spawners.values().iterator();
        while (it.hasNext()) {
            Store.SpawnerData sd = it.next();
            World w = Bukkit.getWorld(sd.world);
            if (w == null || !w.isChunkLoaded(sd.x >> 4, sd.z >> 4)) continue;
            if (w.getBlockAt(sd.x, sd.y, sd.z).getType() != Material.SPAWNER) { it.remove(); continue; }
            List<Loot> list = loot.get(sd.type);
            if (list == null) continue;
            long capacity = cap * sd.stack;
            long stored = sd.stored();
            for (Loot l : list) {
                if (stored >= capacity) break;
                long amt = Math.min(roll(l, (long) sd.stack * perCycle), capacity - stored);
                if (amt > 0) {
                    sd.items.merge(l.m(), amt, Long::sum);
                    stored += amt;
                }
            }
        }
    }

    private long roll(Loot l, long mobs) {
        if (l.max() <= 0) return 0;
        if (mobs <= 32) {
            long t = 0;
            for (long i = 0; i < mobs; i++) t += ThreadLocalRandom.current().nextInt(l.min(), l.max() + 1);
            return t;
        }
        return Math.round(mobs * (l.min() + l.max()) / 2.0);
    }

    // ---------- events ----------
    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        String type = typeOf(e.getItemInHand());
        if (type == null) return;
        Block b = e.getBlockPlaced();
        Store.SpawnerData sd = new Store.SpawnerData();
        sd.world = b.getWorld().getUID();
        sd.x = b.getX();
        sd.y = b.getY();
        sd.z = b.getZ();
        sd.type = type;
        sd.owner = e.getPlayer().getUniqueId();
        st.spawners.put(sd.key(), sd);
        Bukkit.getScheduler().runTask(pl, () -> configureBlock(b, type));
        Util.ok(e.getPlayer(), Util.pretty(type) + " spawner placed. Right-click it to open its storage.");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND) return;
        Block b = e.getClickedBlock();
        if (b == null || b.getType() != Material.SPAWNER) return;
        Store.SpawnerData sd = st.spawners.get(key(b));
        if (sd == null) return;
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        String held = typeOf(hand);
        boolean egg = hand.getType().name().endsWith("_SPAWN_EGG");
        if (p.isSneaking() && held == null && !egg) return; // let people build against it while sneaking
        e.setCancelled(true);
        if (held != null) {
            if (!held.equalsIgnoreCase(sd.type)) { Util.err(p, "That spawner is a different type."); return; }
            int max = pl.getConfig().getInt("spawners.max-stack", 1000);
            if (sd.stack >= max) { Util.err(p, "This spawner stack is full (" + max + ")."); return; }
            int add = p.isSneaking() ? Math.min(hand.getAmount(), max - sd.stack) : 1;
            sd.stack += add;
            hand.setAmount(hand.getAmount() - add);
            Util.ok(p, "Stacked! This spawner is now <white>x" + sd.stack + "<green>.");
            return;
        }
        if (egg) return;
        new Menus.SpawnerStorage(pl, sd).open(p);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (b.getType() != Material.SPAWNER) return;
        Store.SpawnerData sd = st.spawners.get(key(b));
        if (sd == null) return;
        Player p = e.getPlayer();
        if (!p.getInventory().getItemInMainHand().containsEnchantment(Enchantment.SILK_TOUCH)) {
            e.setCancelled(true);
            Util.err(p, "You need a Silk Touch pickaxe to pick up spawners.");
            return;
        }
        if (sd.stack > 1) {
            e.setCancelled(true);
            sd.stack--;
            st.give(p, createItem(sd.type, 1));
            Util.ok(p, "Picked up one spawner. Stack is now <white>x" + sd.stack + "<green>.");
            return;
        }
        e.setDropItems(false);
        e.setExpToDrop(0);
        st.spawners.remove(sd.key());
        for (Map.Entry<Material, Long> en : sd.items.entrySet()) {
            long left = en.getValue();
            while (left > 0) {
                int n = (int) Math.min(left, 64);
                st.addStash(p.getUniqueId(), new ItemStack(en.getKey(), n));
                left -= n;
            }
        }
        if (!sd.items.isEmpty()) Util.info(p, "<yellow>The spawner's stored loot was moved to your <white>/stash<yellow>.");
        st.give(p, createItem(sd.type, 1));
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> b.getType() == Material.SPAWNER && st.spawners.containsKey(key(b)));
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> b.getType() == Material.SPAWNER && st.spawners.containsKey(key(b)));
    }
}
