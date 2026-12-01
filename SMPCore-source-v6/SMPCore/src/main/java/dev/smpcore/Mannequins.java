package dev.smpcore;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Locale;

/**
 * Spawn NPCs. /mannequin gives a placeable item; placing it spawns a mannequin that runs an
 * action (shop, sell, ah, ...) when a player right-clicks it. Ops: sneak + left-click removes one.
 */
public class Mannequins implements Listener {
    public static final List<String> ACTIONS = List.of("shop", "sell", "ah", "orders", "rtp", "tp", "pay", "settings", "homes", "shardshop");

    private final SMPCore pl;
    private final NamespacedKey actionKey;

    public Mannequins(SMPCore pl) {
        this.pl = pl;
        this.actionKey = new NamespacedKey(pl, "mannequin_action");
    }

    public static String label(String a) {
        return switch (a) {
            case "ah" -> "Auction House";
            case "rtp" -> "RTP";
            case "tp" -> "TPA";
            case "shardshop" -> "Shard Shop";
            default -> Util.pretty(a);
        };
    }

    public ItemStack createItem(String action) {
        ItemStack it = new ItemStack(Material.PLAYER_HEAD);
        it.editMeta(m -> {
            m.displayName(Util.c("<gold>Mannequin: <white>" + label(action)));
            m.lore(List.of(Util.c("<gray>Right-click a block to place it."), Util.c("<gray>Players who right-click it open <white>" + label(action) + "<gray>.")));
            m.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        });
        return it;
    }

    private String actionOf(Entity en) {
        return en.getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
    }

    private Entity spawn(Location loc, String action) {
        EntityType type = Registry.ENTITY_TYPE.get(NamespacedKey.minecraft("mannequin"));
        boolean mannequin = type != null;
        if (type == null) type = EntityType.ARMOR_STAND; // fallback if the server has no mannequin entity
        Entity en = loc.getWorld().spawnEntity(loc, type);
        en.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        en.customName(Util.c("<gold><bold>" + label(action).toUpperCase(Locale.ROOT)));
        en.setCustomNameVisible(true);
        en.setInvulnerable(true);
        en.setPersistent(true);
        en.setSilent(true);
        if (mannequin) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "data merge entity " + en.getUniqueId() + " {immovable:1b,hide_description:1b}");
        }
        return en;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack it = e.getItem();
        if (it == null || it.getType() != Material.PLAYER_HEAD || !it.hasItemMeta()) return;
        String action = it.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
        if (action == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (!p.isOp()) { Util.err(p, "Only operators can place mannequins."); return; }
        Block b = e.getClickedBlock();
        if (b == null) return;
        BlockFace f = e.getBlockFace();
        Location loc = b.getRelative(f).getLocation().add(0.5, 0, 0.5);
        loc.setYaw(p.getLocation().getYaw() + 180f);
        spawn(loc, action);
        if (p.getGameMode() != GameMode.CREATIVE) it.setAmount(it.getAmount() - 1);
        Util.ok(p, "Placed the <white>" + label(action) + "<green> mannequin. Sneak + left-click it to remove.");
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEntityEvent e) {
        String action = actionOf(e.getRightClicked());
        if (action == null) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        run(e.getPlayer(), action);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDamage(EntityDamageByEntityEvent e) {
        String action = actionOf(e.getEntity());
        if (action == null) return;
        e.setCancelled(true);
        if (e.getDamager() instanceof Player p && p.isOp() && p.isSneaking()) {
            e.getEntity().remove();
            pl.store.give(p, createItem(action));
            Util.ok(p, "Mannequin removed - item returned.");
        }
    }

    public void run(Player p, String action) {
        switch (action) {
            case "shop" -> new Menus.ShopHome(pl).open(p);
            case "sell" -> new Menus.Sell(pl).open(p);
            case "ah" -> new Menus.Auction(pl, p, "", false).open(p);
            case "orders" -> new Menus.Orders(pl, p, false).open(p);
            case "rtp" -> new Menus.RtpMenu(pl).open(p);
            case "settings" -> new Menus.Settings(pl, p).open(p);
            case "homes" -> new Menus.Homes(pl, p).open(p);
            case "shardshop" -> new Menus.ShardShop(pl, p).open(p);
            case "tp" -> suggest(p, "/tpa ", "Click here, then type a player's name to /tpa them.");
            case "pay" -> suggest(p, "/pay ", "Click here, then type: player amount.");
            default -> { }
        }
    }

    private void suggest(Player p, String cmd, String text) {
        p.sendMessage(Component.text(text, NamedTextColor.YELLOW).clickEvent(ClickEvent.suggestCommand(cmd)));
    }
}
