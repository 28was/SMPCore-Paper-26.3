package dev.smpcore;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;

import java.util.UUID;

public class Listeners implements Listener {
    private final SMPCore pl;
    private final Store st;

    public Listeners(SMPCore pl) {
        this.pl = pl;
        this.st = pl.store;
    }

    // ---------- players ----------
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        boolean isNew = !st.players.containsKey(p.getUniqueId());
        PlayerData d = st.get(p.getUniqueId());
        d.name = p.getName();
        st.index(d);
        if (isNew) d.balance = pl.getConfig().getDouble("starting-balance", 500);
        pl.applyTab(p);
        pl.tools.sweep(p);
        if (isNew && st.spawn != null) p.teleportAsync(st.spawnLocation());
        for (UUID f : d.friends) {
            Player fp = Bukkit.getPlayer(f);
            if (fp != null && !st.get(f).flag(PlayerData.NO_FRIEND_NOTIFY)) Util.info(fp, "<green>● <white>" + p.getName() + "<gray> is online.");
        }
        if (!d.requests.isEmpty()) Util.info(p, "<yellow>You have " + d.requests.size() + " pending friend request(s). <white>/friends");
        if (!d.stash.isEmpty()) Util.info(p, "<yellow>You have " + d.stash.size() + " item(s) waiting in <white>/stash<yellow>.");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        pl.sidebar.remove(e.getPlayer());
    }

    @EventHandler
    public void onChat(AsyncChatEvent e) {
        PlayerData d = st.get(e.getPlayer().getUniqueId());
        if (d.muted) {
            e.setCancelled(true);
            Util.err(e.getPlayer(), "You are muted.");
            return;
        }
        final Rank r = d.rank;
        // Public Chat setting: remove only the viewers who turned it off (the sender always sees their own message)
        e.viewers().removeIf(v -> v instanceof Player rp && !rp.equals(e.getPlayer()) && st.get(rp.getUniqueId()).flag(PlayerData.HIDE_CHAT));
        e.renderer(ChatRenderer.viewerUnaware((source, name, message) -> Component.text()
                .append(Util.c(r.prefix))
                .append(name)
                .append(Component.text(" » ", NamedTextColor.DARK_GRAY))
                .append(message.colorIfAbsent(NamedTextColor.WHITE))
                .build()));
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        st.get(e.getEntity().getUniqueId()).deaths++;
        st.back.put(e.getEntity().getUniqueId(), e.getEntity().getLocation());
        Player k = e.getEntity().getKiller();
        if (k != null && !k.equals(e.getEntity())) st.get(k.getUniqueId()).kills++;
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (pl.staff.frozen.isEmpty() || !pl.staff.frozen.contains(e.getPlayer().getUniqueId())) return;
        if (e.getTo() == null) return;
        if (e.getFrom().getX() != e.getTo().getX() || e.getFrom().getZ() != e.getTo().getZ() || e.getFrom().getY() != e.getTo().getY()) {
            e.setCancelled(true);
        }
    }

    // ---------- GUI plumbing ----------
    @EventHandler
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof Menu m)) return;
        if (m.allowPlace()) { m.click(e); return; }
        e.setCancelled(true);
        if (e.getClickedInventory() == null || e.getClickedInventory() != top) return;
        if (e.getWhoClicked() instanceof Player cp && !st.get(cp.getUniqueId()).flag(PlayerData.NO_CLICK)) {
            cp.playSound(cp.getLocation(), Sound.UI_BUTTON_CLICK, 0.4f, 1.2f);
        }
        m.click(e);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof Menu m) || m.allowPlace()) return;
        for (int slot : e.getRawSlots()) {
            if (slot < top.getSize()) { e.setCancelled(true); return; }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof Menu m) m.close(e);
    }

    // ---------- spawn / double ender chest ----------
    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        if (st.spawn == null || e.isBedSpawn() || e.isAnchorSpawn()) return;
        e.setRespawnLocation(st.spawnLocation());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEnderChest(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block b = e.getClickedBlock();
        if (b == null || b.getType() != Material.ENDER_CHEST) return;
        Player p = e.getPlayer();
        if (p.isSneaking() && !p.getInventory().getItemInMainHand().getType().isAir()) return;
        e.setCancelled(true);
        new Menus.EnderChest(pl, p).open(p);
    }

    @EventHandler(ignoreCancelled = true)
    public void onTeleportBack(PlayerTeleportEvent e) {
        PlayerTeleportEvent.TeleportCause c = e.getCause();
        if (c == PlayerTeleportEvent.TeleportCause.PLUGIN || c == PlayerTeleportEvent.TeleportCause.COMMAND || c == PlayerTeleportEvent.TeleportCause.UNKNOWN) {
            st.back.put(e.getPlayer().getUniqueId(), e.getFrom());
        }
    }
}
