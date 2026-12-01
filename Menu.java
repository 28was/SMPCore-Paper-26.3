package dev.smpcore;

import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/** Base class for every GUI. Clicks are cancelled automatically (see Listeners). */
public abstract class Menu implements InventoryHolder {
    protected Inventory inv;
    protected final SMPCore plugin;

    protected Menu(SMPCore plugin) { this.plugin = plugin; }

    @Override
    public Inventory getInventory() { return inv; }

    public void open(Player p) { p.openInventory(inv); }

    /** Only called for clicks inside the menu's own (top) inventory. */
    public abstract void click(InventoryClickEvent e);

    public void close(InventoryCloseEvent e) {}

    /** Called for open menus on server shutdown (events don't fire then). Must be safe to call twice. */
    public void shutdown(Player p) {}

    /** True for menus where players may put items in (the /sell menu). */
    public boolean allowPlace() { return false; }
}
