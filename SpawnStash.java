package dev.smpcore;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.Locale;

/** /spawnstash: places a ready-made stash in front of you - spawner, chest, ender chest and shulker box. */
public final class SpawnStash {
    private SpawnStash() {}

    private static boolean free(Block b) { return b.getType().isAir() || b.isReplaceable(); }

    private static ItemStack parse(SMPCore pl, String line) {
        String[] parts = line.trim().split("\\s+");
        int amt = 1;
        if (parts.length > 1) {
            try { amt = Math.max(1, Integer.parseInt(parts[1])); } catch (NumberFormatException ignored) { }
        }
        if (parts[0].toLowerCase(Locale.ROOT).startsWith("spawner:")) {
            String type = parts[0].substring(8).toUpperCase(Locale.ROOT);
            return pl.spawners.isValid(type) ? pl.spawners.createItem(type, amt) : null;
        }
        Material m = Material.matchMaterial(parts[0]);
        return m == null ? null : new ItemStack(m, amt);
    }

    private static void fill(SMPCore pl, Inventory inv, List<String> lines) {
        for (String line : lines) {
            ItemStack it = parse(pl, line);
            if (it != null) inv.addItem(it);
        }
    }

    public static void place(SMPCore pl, Player p) {
        BlockFace f = p.getFacing();
        if (f == BlockFace.UP || f == BlockFace.DOWN) f = BlockFace.NORTH;
        Vector dir = f.getDirection();
        Vector side = new Vector(-dir.getZ(), 0, dir.getX());
        Location base = p.getLocation().getBlock().getLocation().add(dir.clone().multiply(2));
        Block[] row = new Block[4];
        for (int i = 0; i < 4; i++) row[i] = base.clone().add(side.clone().multiply(i - 1)).getBlock();

        int placed = 0;
        String type = pl.getConfig().getString("spawn-stash.spawner", "SKELETON").toUpperCase(Locale.ROOT);
        if (free(row[0]) && pl.spawners.placeTracked(row[0], type, p.getUniqueId())) placed++;
        if (free(row[1])) {
            row[1].setType(Material.CHEST);
            if (row[1].getState() instanceof Container c) fill(pl, c.getInventory(), pl.getConfig().getStringList("spawn-stash.chest-items"));
            placed++;
        }
        if (free(row[2])) {
            row[2].setType(Material.ENDER_CHEST);
            placed++;
        }
        if (free(row[3])) {
            row[3].setType(Material.SHULKER_BOX);
            if (row[3].getState() instanceof Container c) fill(pl, c.getInventory(), pl.getConfig().getStringList("spawn-stash.shulker-items"));
            placed++;
        }
        if (placed == 4) Util.ok(p, "Stash placed: spawner, chest, ender chest and shulker box.");
        else Util.info(p, "<yellow>Placed " + placed + "/4 - some spots were blocked. Clear the area in front of you and try again.");
    }
}
