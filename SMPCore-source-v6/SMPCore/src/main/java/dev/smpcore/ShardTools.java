package dev.smpcore;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Shard pickaxe / axe / shovel: break a 3x3 area and self-destruct after N hours.
 * Sell axe: right-click a chest to sell what is inside, right-click the air to open /sell.
 */
public class ShardTools implements Listener {
    private final SMPCore pl;
    private final NamespacedKey kindKey;
    private final NamespacedKey expKey;
    private final NamespacedKey noSellKey;
    private boolean busy = false;

    public ShardTools(SMPCore pl) {
        this.pl = pl;
        this.kindKey = new NamespacedKey(pl, "tool_kind");
        this.expKey = new NamespacedKey(pl, "tool_expires");
        this.noSellKey = new NamespacedKey(pl, "no_sell");
    }

    private static String title(String kind) {
        return switch (kind) {
            case "pickaxe" -> "<light_purple><bold>Shard Pickaxe";
            case "axe" -> "<light_purple><bold>Shard Axe";
            case "shovel" -> "<light_purple><bold>Shard Shovel";
            default -> "<gold><bold>Sell Axe";
        };
    }

    public ItemStack create(String kind, int hours) {
        Material m = switch (kind) {
            case "pickaxe" -> Material.NETHERITE_PICKAXE;
            case "shovel" -> Material.NETHERITE_SHOVEL;
            default -> Material.NETHERITE_AXE;
        };
        long exp = hours > 0 ? System.currentTimeMillis() + hours * 3_600_000L : 0L;
        ItemStack it = new ItemStack(m);
        it.editMeta(meta -> {
            meta.displayName(Util.c(title(kind)));
            meta.lore(lore(kind, exp));
            meta.getPersistentDataContainer().set(kindKey, PersistentDataType.STRING, kind);
            meta.getPersistentDataContainer().set(expKey, PersistentDataType.LONG, exp);
        });
        Util.applyEnchants(it, pl.getConfig().getStringList("shard-tools.enchants"));
        return it;
    }

    private List<Component> lore(String kind, long exp) {
        List<Component> l = new ArrayList<>();
        if (kind.equals("sellaxe")) {
            l.add(Util.c("<gray>Right-click a chest to sell what's inside."));
            l.add(Util.c("<gray>Right-click the air to open <white>/sell<gray>."));
        } else {
            l.add(Util.c("<gray>Breaks a <white>3x3<gray> area."));
        }
        if (exp > 0) {
            l.add(Util.c(""));
            l.add(Util.c("<red>Self-destructs in <white>" + Util.duration(exp - System.currentTimeMillis())));
        }
        return l;
    }

    public String kindOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(kindKey, PersistentDataType.STRING);
    }

    private long expiresOf(ItemStack it) {
        Long v = it.getItemMeta().getPersistentDataContainer().get(expKey, PersistentDataType.LONG);
        return v == null ? 0L : v;
    }

    private boolean expired(ItemStack it) {
        long e = expiresOf(it);
        return e > 0 && e <= System.currentTimeMillis();
    }

    private String displayName(String k) { return k.equals("sellaxe") ? "Sell Axe" : "Shard " + Util.pretty(k); }

    /** Removes expired tools and refreshes the countdown on the others. */
    public void sweep(Player p) {
        PlayerInventory inv = p.getInventory();
        long now = System.currentTimeMillis();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            String k = kindOf(it);
            if (k == null) continue;
            long exp = expiresOf(it);
            if (exp <= 0) continue;
            if (exp <= now) {
                inv.setItem(i, null);
                Util.err(p, "Your " + displayName(k) + " self-destructed.");
            } else {
                it.editMeta(meta -> meta.lore(lore(k, exp)));
                inv.setItem(i, it);
            }
        }
    }

    /** Items bought with shards are tagged so they can't be sold for money (config sell.shard-items-sellable). */
    public void markNoSell(ItemStack it) {
        it.editMeta(m -> m.getPersistentDataContainer().set(noSellKey, PersistentDataType.BYTE, (byte) 1));
    }

    public boolean isNoSell(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(noSellKey, PersistentDataType.BYTE);
    }

    /** Extra blocks cost durability too (Unbreaking respected). The extra blocks can never destroy the tool. */
    private void wear(Player p, ItemStack tool, int uses) {
        int unb = tool.getEnchantmentLevel(Enchantment.UNBREAKING);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int dmg = 0;
        for (int i = 0; i < uses; i++) if (unb <= 0 || r.nextInt(unb + 1) == 0) dmg++;
        if (dmg <= 0) return;
        final int max = tool.getType().getMaxDurability();
        final int add = dmg;
        tool.editMeta(Damageable.class, dm -> {
            if (dm.isUnbreakable()) return;
            dm.setDamage(Math.min(max - 1, dm.getDamage() + add));
        });
        p.getInventory().setItemInMainHand(tool);
    }

    private boolean valid(Block b, String kind) {
        Material m = b.getType();
        if (m.isAir() || m == Material.SPAWNER || m.getHardness() < 0) return false;
        boolean ok = switch (kind) {
            case "pickaxe" -> Tag.MINEABLE_PICKAXE.isTagged(m);
            case "axe" -> Tag.MINEABLE_AXE.isTagged(m);
            case "shovel" -> Tag.MINEABLE_SHOVEL.isTagged(m);
            default -> false;
        };
        return ok && !(b.getState() instanceof Container);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (busy) return;
        Player p = e.getPlayer();
        ItemStack tool = p.getInventory().getItemInMainHand();
        String kind = kindOf(tool);
        if (kind == null || kind.equals("sellaxe")) return;
        if (expired(tool)) {
            p.getInventory().setItemInMainHand(null);
            e.setCancelled(true);
            Util.err(p, "Your " + displayName(kind) + " self-destructed.");
            return;
        }
        // sneak = mine a single block; creative never uses the 3x3; no permission = behaves like a normal tool
        if (p.isSneaking() || p.getGameMode() == GameMode.CREATIVE || !p.hasPermission("smpcore.shardtools")) return;
        BlockFace face = p.getTargetBlockFace(6);
        if (face == null) return;
        Block c = e.getBlock();
        float centerHardness = c.getType().getHardness();
        int broken = 0;
        busy = true;
        try {
            for (int a = -1; a <= 1; a++) {
                for (int b = -1; b <= 1; b++) {
                    if (a == 0 && b == 0) continue;
                    Block nb = switch (face) {
                        case UP, DOWN -> c.getRelative(a, 0, b);
                        case NORTH, SOUTH -> c.getRelative(a, b, 0);
                        default -> c.getRelative(0, b, a);
                    };
                    if (!valid(nb, kind)) continue;
                    // never break something tougher than the block you aimed at (obsidian, debris, ...)
                    if (nb.getType().getHardness() > centerHardness + 0.01f) continue;
                    BlockBreakEvent ev = new BlockBreakEvent(nb, p); // lets protection plugins veto each block
                    Bukkit.getPluginManager().callEvent(ev);
                    if (ev.isCancelled()) continue;
                    if (ev.isDropItems()) nb.breakNaturally(tool);
                    else nb.setType(Material.AIR);
                    broken++;
                }
            }
        } finally {
            busy = false;
        }
        if (broken > 0) wear(p, tool, broken);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_BLOCK && a != Action.RIGHT_CLICK_AIR) return;
        Player p = e.getPlayer();
        ItemStack tool = p.getInventory().getItemInMainHand();
        if (!"sellaxe".equals(kindOf(tool))) return;
        if (expired(tool)) {
            p.getInventory().setItemInMainHand(null);
            Util.err(p, "Your Sell Axe self-destructed.");
            return;
        }
        if (!p.hasPermission("smpcore.sellaxe")) {
            Util.err(p, "You don't have permission to use the Sell Axe.");
            return;
        }
        if (a == Action.RIGHT_CLICK_AIR) {
            new Menus.Sell(pl).open(p);
            return;
        }
        Block b = e.getClickedBlock();
        if (b == null) return;
        Material bm = b.getType();
        if (bm != Material.CHEST && bm != Material.TRAPPED_CHEST && bm != Material.BARREL) return;
        if (!(b.getState() instanceof Container c)) return;
        e.setCancelled(true); // a protection plugin that cancelled the click never gets here (ignoreCancelled)
        if (c.isLocked()) {
            Util.err(p, "That container is locked.");
            return;
        }
        Inventory inv = c.getInventory();
        double total = 0;
        int sold = 0;
        int skipped = 0;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.getType().isAir()) continue;
            double unit = pl.store.unitPrice(it);
            if (unit <= 0) { skipped++; continue; } // non-sellable items stay in the chest untouched
            total += unit * it.getAmount();
            sold += it.getAmount();
            inv.setItem(i, null);
        }
        if (sold == 0) {
            Util.info(p, "Nothing sellable in that chest" + (skipped > 0 ? " (" + skipped + " stack(s) can't be sold)." : "."));
            return;
        }
        total = Util.round2(total);
        pl.store.deposit(p.getUniqueId(), total);
        Util.ok(p, "Sold <white>" + sold + " items <green>for " + Util.money(total) + "."
                + (skipped > 0 ? " <gray>(" + skipped + " unsellable stack(s) left in the chest)" : ""));
    }
}
