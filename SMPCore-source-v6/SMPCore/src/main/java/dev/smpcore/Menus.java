package dev.smpcore;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;

public final class Menus {
    private Menus() {}

    static ItemStack pane() { return Util.item(Material.GRAY_STAINED_GLASS_PANE, " "); }

    static void border(Inventory inv) { for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane()); }

    /** slot grid used by 3-4 row menus: 10..16, 19..25, 28..34 */
    static int gridSlot(int i) { return 10 + i + (i / 7) * 2; }

    // ============================== SHOP ==============================
    public static class ShopHome extends Menu {
        private final List<String> keys = new ArrayList<>();

        public ShopHome(SMPCore pl) {
            super(pl);
            inv = Bukkit.createInventory(this, 27, Util.c("<dark_gray>Shop"));
            border(inv);
            ConfigurationSection cats = pl.getConfig().getConfigurationSection("shop.categories");
            if (cats == null) return;
            for (String k : cats.getKeys(false)) {
                if (keys.size() >= 7) break;
                Material icon = Util.mat(cats.getString(k + ".icon"), Material.CHEST);
                inv.setItem(10 + keys.size(), Util.item(icon, cats.getString(k + ".name", k), "<gray>Click to browse"));
                keys.add(k);
            }
        }

        @Override
        public void click(InventoryClickEvent e) {
            int idx = e.getSlot() - 10;
            if (idx >= 0 && idx < keys.size()) new ShopCategory(plugin, keys.get(idx)).open((Player) e.getWhoClicked());
        }
    }

    public static class ShopCategory extends Menu {
        private final String key;
        private int page;
        private final List<Material> mats = new ArrayList<>();
        private final List<Double> buys = new ArrayList<>();
        private final List<Double> sells = new ArrayList<>();
        private final List<String> descs = new ArrayList<>();

        public ShopCategory(SMPCore pl, String key) { this(pl, key, 0); }

        public ShopCategory(SMPCore pl, String key, int page) {
            super(pl);
            this.key = key;
            this.page = page;
            String base = "shop.categories." + key;
            inv = Bukkit.createInventory(this, 54, Util.c("<dark_gray>Shop - " + pl.getConfig().getString(base + ".name", key)));
            ConfigurationSection items = pl.getConfig().getConfigurationSection(base + ".items");
            if (items != null) {
                for (String k : items.getKeys(false)) {
                    Material mat = Material.matchMaterial(k);
                    double buy = items.getDouble(k + ".buy", 0);
                    if (mat == null || buy <= 0) continue;
                    mats.add(mat);
                    buys.add(buy);
                    sells.add(items.getDouble(k + ".sell", 0));
                    descs.add(items.getString(k + ".desc"));
                }
            }
            render();
        }

        private void render() {
            inv.clear();
            int pages = Math.max(1, (mats.size() + 44) / 45);
            if (page >= pages) page = pages - 1;
            if (page < 0) page = 0;
            double confirm = plugin.getConfig().getDouble("shop.confirm-over", 25000);
            for (int i = 0; i < 45; i++) {
                int idx = page * 45 + i;
                if (idx >= mats.size()) break;
                ItemStack it = new ItemStack(mats.get(idx));
                double buy = buys.get(idx);
                double sell = sells.get(idx);
                String desc = descs.get(idx);
                it.editMeta(meta -> {
                    List<Component> lore = new ArrayList<>();
                    if (desc != null) lore.add(Util.c("<gray>" + desc));
                    lore.add(Util.c("<gray>Buy: <green>" + Util.money(buy)));
                    lore.add(Util.c(sell > 0 ? "<gray>Sell: <green>" + Util.money(sell) : "<gray>Cannot be sold"));
                    lore.add(Util.c(""));
                    lore.add(Util.c("<yellow>Left: 1  <gray>|  <yellow>Right: 16  <gray>|  <yellow>Shift: 64"));
                    if (buy >= confirm) lore.add(Util.c("<red>Asks for confirmation"));
                    meta.lore(lore);
                });
                inv.setItem(i, it);
            }
            for (int i = 45; i < 54; i++) inv.setItem(i, pane());
            if (page > 0) inv.setItem(45, Util.item(Material.ARROW, "<yellow>Previous page"));
            if (page < pages - 1) inv.setItem(53, Util.item(Material.ARROW, "<yellow>Next page"));
            inv.setItem(49, Util.item(Material.BARRIER, "<red>Back to categories"));
            inv.setItem(51, Util.item(Material.PAPER, "<yellow>Page " + (page + 1) + "/" + pages, "<gray>" + mats.size() + " items"));
        }

        private void purchase(Player p, Material mat, int qty, double cost) {
            if (!plugin.store.withdraw(p.getUniqueId(), cost)) {
                Util.err(p, "You need " + Util.money(cost) + " (you have " + Util.money(plugin.store.get(p.getUniqueId()).balance) + ").");
                return;
            }
            plugin.store.give(p, new ItemStack(mat, qty));
            Util.ok(p, "Bought <white>" + qty + "x " + Util.pretty(mat.name()) + " <green>for " + Util.money(cost) + ".");
        }

        @Override
        public void click(InventoryClickEvent e) {
            Player p = (Player) e.getWhoClicked();
            int s = e.getSlot();
            if (s == 49) { new ShopHome(plugin).open(p); return; }
            if (s == 45 && page > 0) { page--; render(); return; }
            if (s == 53) { page++; render(); return; }
            if (s >= 45) return;
            int idx = page * 45 + s;
            if (idx >= mats.size()) return;
            Material mat = mats.get(idx);
            int want = e.isShiftClick() ? 64 : e.isRightClick() ? 16 : 1;
            int qty = Math.max(1, Math.min(want, mat.getMaxStackSize())); // tools/armor/elytra: one at a time
            double cost = Util.round2(buys.get(idx) * qty);
            int pg = page;
            if (cost >= plugin.getConfig().getDouble("shop.confirm-over", 25000)) {
                new Confirm(plugin, new ItemStack(mat, Math.min(qty, 64)),
                        "<gray>Buy <white>" + qty + "x " + Util.pretty(mat.name()) + " <gray>for <green>" + Util.money(cost),
                        pp -> { purchase(pp, mat, qty, cost); new ShopCategory(plugin, key, pg).open(pp); },
                        pp -> new ShopCategory(plugin, key, pg).open(pp)).open(p);
                return;
            }
            purchase(p, mat, qty, cost);
        }
    }

    // ============================== SELL ==============================
    public static class Sell extends Menu {
        private boolean done = false;

        public Sell(SMPCore pl) {
            super(pl);
            inv = Bukkit.createInventory(this, 54, Util.c("<dark_gray>Sell - put items in, then close"));
        }

        @Override public boolean allowPlace() { return true; }

        @Override public void click(InventoryClickEvent e) {}

        @Override
        public void close(InventoryCloseEvent e) { shutdown((Player) e.getPlayer()); }

        @Override
        public void shutdown(Player p) {
            if (done) return;
            done = true;
            double total = 0;
            int sold = 0;
            for (ItemStack it : inv.getContents()) {
                if (it == null || it.getType().isAir()) continue;
                double unit = plugin.store.unitPrice(it);
                if (unit > 0) {
                    total += unit * it.getAmount();
                    sold += it.getAmount();
                } else {
                    plugin.store.give(p, it);
                }
            }
            inv.clear();
            if (total > 0) {
                total = Util.round2(total);
                plugin.store.deposit(p.getUniqueId(), total);
                Util.ok(p, "Sold <white>" + sold + " items <green>for " + Util.money(total) + ".");
            } else {
                Util.info(p, "Nothing sold.");
            }
        }
    }

    // ============================== AUCTION ==============================
    public static class Auction extends Menu {
        private final UUID viewer;
        private final String filter;
        private boolean mine;
        private int page = 0;
        private final List<Store.Listing> shown = new ArrayList<>();

        public Auction(SMPCore pl, Player viewer, String filter, boolean mine) {
            super(pl);
            this.viewer = viewer.getUniqueId();
            this.filter = filter.toLowerCase(Locale.ROOT);
            this.mine = mine;
            inv = Bukkit.createInventory(this, 54, Util.c("<dark_gray>Auction House"));
            render();
        }

        private void render() {
            inv.clear();
            shown.clear();
            List<Store.Listing> all = new ArrayList<>(plugin.store.listings.values());
            Collections.reverse(all);
            for (Store.Listing l : all) {
                if (mine && !l.seller.equals(viewer)) continue;
                if (!filter.isEmpty() && !l.item.getType().name().toLowerCase(Locale.ROOT).contains(filter)) continue;
                shown.add(l);
            }
            int pages = Math.max(1, (shown.size() + 44) / 45);
            if (page >= pages) page = pages - 1;
            if (page < 0) page = 0;
            for (int i = 0; i < 45; i++) {
                int idx = page * 45 + i;
                if (idx >= shown.size()) break;
                inv.setItem(i, display(shown.get(idx)));
            }
            for (int i = 45; i < 54; i++) inv.setItem(i, pane());
            if (page > 0) inv.setItem(45, Util.item(Material.ARROW, "<yellow>Previous page"));
            if (page < pages - 1) inv.setItem(53, Util.item(Material.ARROW, "<yellow>Next page"));
            inv.setItem(48, Util.item(mine ? Material.CHEST : Material.ENDER_CHEST,
                    mine ? "<yellow>Showing: your listings" : "<yellow>Showing: all listings", "<gray>Click to toggle"));
            inv.setItem(49, Util.item(Material.CLOCK, "<yellow>Refresh", "<gray>Page " + (page + 1) + "/" + pages));
            inv.setItem(50, Util.item(Material.OAK_SIGN, "<yellow>How to sell", "<gray>Hold an item and type", "<white>/ah sell [price]"));
        }

        private ItemStack display(Store.Listing l) {
            ItemStack d = l.item.clone();
            boolean own = l.seller.equals(viewer);
            d.editMeta(m -> {
                List<Component> lore = m.lore() == null ? new ArrayList<>() : new ArrayList<>(m.lore());
                lore.add(Util.c(""));
                lore.add(Util.c("<gray>Price: <green>" + Util.money(l.price)));
                lore.add(Util.c("<gray>Seller: <white>" + l.sellerName));
                lore.add(Util.c("<gray>Expires in: <white>" + Util.duration(l.expires - System.currentTimeMillis())));
                lore.add(Util.c(own ? "<red>Click to cancel your listing" : "<yellow>Click to buy"));
                m.lore(lore);
            });
            return d;
        }

        @Override
        public void click(InventoryClickEvent e) {
            Player p = (Player) e.getWhoClicked();
            int s = e.getSlot();
            if (s < 45) {
                int idx = page * 45 + s;
                if (idx < shown.size()) plugin.store.buyListing(p, shown.get(idx));
            } else if (s == 45 && page > 0) page--;
            else if (s == 53) page++;
            else if (s == 48) { mine = !mine; page = 0; }
            render();
        }
    }

    // ============================== ORDERS ==============================
    public static class Orders extends Menu {
        private final UUID viewer;
        private boolean mine;
        private int page = 0;
        private final List<Store.Order> shown = new ArrayList<>();

        public Orders(SMPCore pl, Player viewer, boolean mine) {
            super(pl);
            this.viewer = viewer.getUniqueId();
            this.mine = mine;
            inv = Bukkit.createInventory(this, 54, Util.c("<dark_gray>Orders"));
            render();
        }

        private void render() {
            inv.clear();
            shown.clear();
            List<Store.Order> all = new ArrayList<>(plugin.store.orders.values());
            Collections.reverse(all);
            for (Store.Order o : all) {
                if (mine && !o.owner.equals(viewer)) continue;
                shown.add(o);
            }
            int pages = Math.max(1, (shown.size() + 44) / 45);
            if (page >= pages) page = pages - 1;
            if (page < 0) page = 0;
            for (int i = 0; i < 45; i++) {
                int idx = page * 45 + i;
                if (idx >= shown.size()) break;
                inv.setItem(i, display(shown.get(idx)));
            }
            for (int i = 45; i < 54; i++) inv.setItem(i, pane());
            if (page > 0) inv.setItem(45, Util.item(Material.ARROW, "<yellow>Previous page"));
            if (page < pages - 1) inv.setItem(53, Util.item(Material.ARROW, "<yellow>Next page"));
            inv.setItem(48, Util.item(mine ? Material.CHEST : Material.ENDER_CHEST,
                    mine ? "<yellow>Showing: your orders" : "<yellow>Showing: all orders", "<gray>Click to toggle"));
            inv.setItem(49, Util.item(Material.CLOCK, "<yellow>Refresh", "<gray>Page " + (page + 1) + "/" + pages));
            inv.setItem(50, Util.item(Material.OAK_SIGN, "<yellow>Create an order", "<white>/order [item] [amount] [price-each]"));
        }

        private ItemStack display(Store.Order o) {
            ItemStack d = new ItemStack(o.mat);
            boolean own = o.owner.equals(viewer);
            int rem = o.amount - o.filled;
            d.editMeta(m -> m.lore(List.of(
                    Util.c("<gray>Wanted: <white>" + rem + "<gray>/<white>" + o.amount),
                    Util.c("<gray>Price each: <green>" + Util.money(o.price)),
                    Util.c("<gray>Buyer: <white>" + o.ownerName),
                    Util.c(""),
                    Util.c(own ? "<red>Click to cancel (refunds the rest)" : "<yellow>Click to deliver items from your inventory"))));
            return d;
        }

        @Override
        public void click(InventoryClickEvent e) {
            Player p = (Player) e.getWhoClicked();
            int s = e.getSlot();
            if (s < 45) {
                int idx = page * 45 + s;
                if (idx < shown.size()) plugin.store.fillOrder(p, shown.get(idx));
            } else if (s == 45 && page > 0) page--;
            else if (s == 53) page++;
            else if (s == 48) { mine = !mine; page = 0; }
            render();
        }
    }

    // ============================== STASH ==============================
    public static class Stash extends Menu {
        private final PlayerData owner;
        private final boolean viewOnly;
        private int page = 0;

        public Stash(SMPCore pl, PlayerData owner, boolean viewOnly) {
            super(pl);
            this.owner = owner;
            this.viewOnly = viewOnly;
            inv = Bukkit.createInventory(this, 54, Util.c("<dark_gray>Stash" + (viewOnly ? " (view only)" : "")));
            render();
        }

        private void render() {
            inv.clear();
            List<ItemStack> list = owner.stash;
            int pages = Math.max(1, (list.size() + 44) / 45);
            if (page >= pages) page = pages - 1;
            if (page < 0) page = 0;
            for (int i = 0; i < 45; i++) {
                int idx = page * 45 + i;
                if (idx >= list.size()) break;
                ItemStack d = list.get(idx).clone();
                if (!viewOnly) {
                    d.editMeta(m -> {
                        List<Component> lore = m.lore() == null ? new ArrayList<>() : new ArrayList<>(m.lore());
                        lore.add(Util.c("<yellow>Click to collect"));
                        m.lore(lore);
                    });
                }
                inv.setItem(i, d);
            }
            for (int i = 45; i < 54; i++) inv.setItem(i, pane());
            if (page > 0) inv.setItem(45, Util.item(Material.ARROW, "<yellow>Previous page"));
            if (page < pages - 1) inv.setItem(53, Util.item(Material.ARROW, "<yellow>Next page"));
            inv.setItem(49, Util.item(Material.ENDER_CHEST, "<yellow>Stash", "<gray>Items waiting: <white>" + list.size(),
                    "<gray>Expired auctions, filled orders and", "<gray>overflow items end up here."));
        }

        @Override
        public void click(InventoryClickEvent e) {
            Player p = (Player) e.getWhoClicked();
            int s = e.getSlot();
            if (s == 45 && page > 0) page--;
            else if (s == 53) page++;
            else if (s < 45 && !viewOnly) {
                int idx = page * 45 + s;
                if (idx < owner.stash.size()) {
                    ItemStack it = owner.stash.get(idx);
                    Map<Integer, ItemStack> left = p.getInventory().addItem(it.clone());
                    if (left.isEmpty()) owner.stash.remove(idx);
                    else {
                        owner.stash.set(idx, left.values().iterator().next());
                        Util.err(p, "Your inventory is full.");
                    }
                }
            }
            render();
        }
    }

    // ============================== SPAWNER STORAGE ==============================
    public static class SpawnerStorage extends Menu {
        private final Store.SpawnerData sd;
        private final List<Material> shown = new ArrayList<>();

        public SpawnerStorage(SMPCore pl, Store.SpawnerData sd) {
            super(pl);
            this.sd = sd;
            inv = Bukkit.createInventory(this, 54, Util.c("<dark_gray>" + Util.pretty(sd.type) + " Spawner"));
            render();
        }

        private double value() {
            double v = 0;
            for (Map.Entry<Material, Long> en : sd.items.entrySet()) {
                v += plugin.store.materialPrice(en.getKey()) * en.getValue();
            }
            return v;
        }

        private void render() {
            inv.clear();
            shown.clear();
            for (Map.Entry<Material, Long> en : sd.items.entrySet()) {
                if (en.getValue() <= 0 || shown.size() >= 45) continue;
                shown.add(en.getKey());
            }
            for (int i = 0; i < shown.size(); i++) {
                Material m = shown.get(i);
                long amt = sd.items.get(m);
                ItemStack it = new ItemStack(m, (int) Math.min(64, amt));
                it.editMeta(meta -> meta.lore(List.of(
                        Util.c("<gray>Stored: <white>" + amt),
                        Util.c("<yellow>Click: take a stack  <gray>|  <yellow>Shift: take as much as fits"))));
                inv.setItem(i, it);
            }
            for (int i = 45; i < 54; i++) inv.setItem(i, pane());
            long cap = plugin.getConfig().getLong("spawners.capacity-per-spawner", 5000) * sd.stack;
            inv.setItem(45, Util.item(Material.SPAWNER, "<yellow>" + Util.pretty(sd.type) + " Spawner",
                    "<gray>Stack: <white>x" + sd.stack, "<gray>Stored: <white>" + sd.stored() + "<gray>/<white>" + cap));
            inv.setItem(48, Util.item(Material.HOPPER, "<green>Collect all", "<gray>Moves everything that fits", "<gray>into your inventory"));
            inv.setItem(50, Util.item(Material.GOLD_INGOT, "<gold>Sell all", "<gray>Sells everything that has a price", "<gray>Worth: <green>" + Util.money(value())));
        }

        private void take(Player p, Material m, int want) {
            if (want <= 0) return;
            Map<Integer, ItemStack> left = p.getInventory().addItem(new ItemStack(m, want));
            int notFit = 0;
            for (ItemStack l : left.values()) notFit += l.getAmount();
            long given = want - notFit;
            if (given > 0) sd.items.merge(m, -given, Long::sum);
            if (sd.items.getOrDefault(m, 0L) <= 0) sd.items.remove(m);
        }

        @Override
        public void click(InventoryClickEvent e) {
            Player p = (Player) e.getWhoClicked();
            int s = e.getSlot();
            if (s < shown.size()) {
                Material m = shown.get(s);
                long have = sd.items.getOrDefault(m, 0L);
                int want = e.isShiftClick() ? (int) Math.min(have, 2304) : (int) Math.min(have, m.getMaxStackSize());
                take(p, m, want);
            } else if (s == 48) {
                for (Material m : new ArrayList<>(sd.items.keySet())) take(p, m, (int) Math.min(sd.items.get(m), 2304));
            } else if (s == 50) {
                double total = 0;
                for (Material m : new ArrayList<>(sd.items.keySet())) {
                    double pr = plugin.store.materialPrice(m);
                    if (pr <= 0) continue;
                    total += pr * sd.items.get(m);
                    sd.items.remove(m);
                }
                if (total > 0) {
                    total = Util.round2(total);
                    plugin.store.deposit(p.getUniqueId(), total);
                    Util.ok(p, "Sold spawner loot for <white>" + Util.money(total) + "<green>.");
                } else {
                    Util.info(p, "Nothing sellable in here.");
                }
            }
            render();
        }
    }

    // ============================== SHARD SHOP ==============================
    public static class ShardShop extends Menu {
        private final UUID viewer;
        private int page = 0;
        private final List<String> ids = new ArrayList<>();

        public ShardShop(SMPCore pl, Player p) {
            super(pl);
            viewer = p.getUniqueId();
            inv = Bukkit.createInventory(this, 54, Util.c("<dark_gray>Shard Shop"));
            ConfigurationSection sec = pl.getConfig().getConfigurationSection("shard-shop.items");
            if (sec != null) {
                for (String id : sec.getKeys(false)) {
                    ConfigurationSection e = sec.getConfigurationSection(id);
                    if (e == null) continue;
                    if (e.isString("item") && Material.matchMaterial(e.getString("item")) == null) continue;
                    ids.add(id);
                }
            }
            render();
        }

        /** Builds the item a shop entry gives (null for command entries / bad config). Real items, real enchantments. */
        static ItemStack build(SMPCore pl, ConfigurationSection e) {
            if (e.isString("tool")) {
                String kind = e.getString("tool").toLowerCase(Locale.ROOT);
                int def = kind.equals("sellaxe") ? pl.getConfig().getInt("shard-tools.sell-axe-hours", 0) : pl.getConfig().getInt("shard-tools.hours", 24);
                return pl.tools.create(kind, e.getInt("hours", def));
            }
            if (e.isString("spawner")) {
                String t = e.getString("spawner").toUpperCase(Locale.ROOT);
                return pl.spawners.isValid(t) ? pl.spawners.createItem(t, 1) : null;
            }
            if (e.isString("item")) {
                Material mat = Material.matchMaterial(e.getString("item"));
                if (mat == null) return null;
                ItemStack it = new ItemStack(mat, Math.max(1, e.getInt("amount", 1)));
                if (e.isString("name")) it.editMeta(meta -> meta.displayName(Util.c(e.getString("name"))));
                Util.applyEnchants(it, e.getStringList("enchants"));
                pl.tools.markNoSell(it); // shard purchases can't be turned back into money
                return it;
            }
            return null;
        }

        private void render() {
            inv.clear();
            int pages = Math.max(1, (ids.size() + 44) / 45);
            if (page >= pages) page = pages - 1;
            if (page < 0) page = 0;
            PlayerData d = plugin.store.get(viewer);
            long over = plugin.getConfig().getLong("shard-shop.confirm-over", 0);
            ConfigurationSection sec = plugin.getConfig().getConfigurationSection("shard-shop.items");
            for (int i = 0; i < 45; i++) {
                int idx = page * 45 + i;
                if (idx >= ids.size() || sec == null) break;
                ConfigurationSection e = sec.getConfigurationSection(ids.get(idx));
                if (e == null) continue;
                ItemStack base = build(plugin, e);
                boolean fallback = base == null;
                ItemStack shown = fallback ? new ItemStack(Util.mat(e.getString("icon"), Material.NETHER_STAR)) : base;
                String nm = e.getString("name");
                long cost = e.getLong("cost");
                shown.editMeta(meta -> {
                    if (fallback && nm != null) meta.displayName(Util.c(nm));
                    List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
                    lore.add(Util.c(""));
                    lore.add(Util.c("<gray>Cost: <aqua>" + Util.compact(cost) + " shards"));
                    lore.add(Util.c("<gray>You have: <aqua>" + Util.compact(d.shards)));
                    lore.add(Util.c("<yellow>Click to buy" + (over > 0 && cost >= over ? " <red>(asks for confirmation)" : "")));
                    meta.lore(lore);
                });
                inv.setItem(i, shown);
            }
            for (int i = 45; i < 54; i++) inv.setItem(i, pane());
            if (page > 0) inv.setItem(45, Util.item(Material.ARROW, "<yellow>Previous page"));
            if (page < pages - 1) inv.setItem(53, Util.item(Material.ARROW, "<yellow>Next page"));
            inv.setItem(49, Util.item(Material.AMETHYST_SHARD, "<aqua>Shards: " + Util.compact(d.shards), "<gray>Earn them by playing", "<gray>Page " + (page + 1) + "/" + pages));
        }

        private void reopen(Player p, int pg) {
            ShardShop sh = new ShardShop(plugin, p);
            sh.page = pg;
            sh.render();
            sh.open(p);
        }

        private void buy(Player p, String id) {
            ConfigurationSection sec = plugin.getConfig().getConfigurationSection("shard-shop.items." + id);
            if (sec == null) return;
            long cost = sec.getLong("cost");
            PlayerData d = plugin.store.get(p.getUniqueId());
            if (d.shards < cost) { Util.err(p, "You need " + Util.compact(cost) + " shards (you have " + Util.compact(d.shards) + ")."); return; }
            if (sec.isString("command")) {
                d.shards -= cost;
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), sec.getString("command").replace("%player%", p.getName()));
            } else {
                ItemStack give = build(plugin, sec);
                if (give == null) { Util.err(p, "That offer is misconfigured."); return; }
                d.shards -= cost;
                plugin.store.give(p, give);
            }
            Util.ok(p, "Purchased for <aqua>" + Util.compact(cost) + " shards<green>. Remaining: <aqua>" + Util.compact(d.shards));
        }

        @Override
        public void click(InventoryClickEvent e) {
            Player p = (Player) e.getWhoClicked();
            int s = e.getSlot();
            if (s == 45 && page > 0) { page--; render(); return; }
            if (s == 53) { page++; render(); return; }
            if (s >= 45) return;
            int idx = page * 45 + s;
            if (idx >= ids.size()) return;
            String id = ids.get(idx);
            ConfigurationSection sec = plugin.getConfig().getConfigurationSection("shard-shop.items." + id);
            if (sec == null) return;
            long cost = sec.getLong("cost");
            if (plugin.store.get(p.getUniqueId()).shards < cost) {
                Util.err(p, "You need " + Util.compact(cost) + " shards (you have " + Util.compact(plugin.store.get(p.getUniqueId()).shards) + ").");
                return;
            }
            long confirmOver = plugin.getConfig().getLong("shard-shop.confirm-over", 0);
            if (confirmOver > 0 && cost >= confirmOver) {
                ItemStack base = build(plugin, sec);
                ItemStack shown = base != null ? base : new ItemStack(Util.mat(sec.getString("icon"), Material.NETHER_STAR));
                int pg = page;
                new Confirm(plugin, shown, "<gray>Cost: <aqua>" + Util.compact(cost) + " shards",
                        pp -> { buy(pp, id); reopen(pp, pg); },
                        pp -> reopen(pp, pg)).open(p);
                return;
            }
            buy(p, id);
            render();
        }
    }

    // ============================== CONFIRM ==============================
    public static class Confirm extends Menu {
        private final java.util.function.Consumer<Player> yes;
        private final java.util.function.Consumer<Player> no;

        public Confirm(SMPCore pl, ItemStack shown, String line, java.util.function.Consumer<Player> yes, java.util.function.Consumer<Player> no) {
            super(pl);
            this.yes = yes;
            this.no = no;
            inv = Bukkit.createInventory(this, 27, Util.c("<dark_gray>Confirm purchase"));
            border(inv);
            ItemStack show = shown.clone();
            show.editMeta(meta -> {
                List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
                lore.add(Util.c(""));
                lore.add(Util.c(line));
                meta.lore(lore);
            });
            inv.setItem(11, Util.item(Material.LIME_STAINED_GLASS_PANE, "<green>Confirm purchase", line));
            inv.setItem(13, show);
            inv.setItem(15, Util.item(Material.RED_STAINED_GLASS_PANE, "<red>Cancel"));
        }

        @Override
        public void click(InventoryClickEvent e) {
            Player p = (Player) e.getWhoClicked();
            int s = e.getSlot();
            if (s == 11) yes.accept(p);
            else if (s == 15) no.accept(p);
        }
    }

    // ============================== HOMES ==============================
    public static class Homes extends Menu {
        private static final int PER_PAGE = 7;
        private final UUID owner;
        private int page = 0;
        private final List<String> names = new ArrayList<>();

        public Homes(SMPCore pl, Player p) {
            super(pl);
            owner = p.getUniqueId();
            inv = Bukkit.createInventory(this, 36, Util.c(pl.getConfig().getString("homes-gui.title", "<dark_gray>Homes")));
            render();
        }

        private int total(PlayerData d) {
            int t = Math.max(plugin.store.limit(d, "homes"), d.homes.size());
            if (plugin.getConfig().getBoolean("homes-gui.show-locked", true)) t = Math.max(t, PER_PAGE);
            return t;
        }

        private void render() {
            PlayerData d = plugin.store.get(owner);
            names.clear();
            names.addAll(d.homes.keySet());
            int limit = plugin.store.limit(d, "homes");
            int total = total(d);
            int pages = Math.max(1, (total + PER_PAGE - 1) / PER_PAGE);
            if (page >= pages) page = pages - 1;
            if (page < 0) page = 0;
            border(inv);
            String hint = plugin.getConfig().getString("homes-gui.locked-hint", "Locked");
            for (int col = 0; col < PER_PAGE; col++) {
                int idx = page * PER_PAGE + col;
                if (idx >= total) continue;
                if (idx < names.size()) {
                    String name = names.get(idx);
                    org.bukkit.Location l = Store.dec(d.homes.get(name));
                    String where = l == null ? "<red>world missing" : "<white>" + l.getBlockX() + ", " + l.getBlockY() + ", " + l.getBlockZ();
                    inv.setItem(10 + col, Util.item(Material.BLUE_BED, "<aqua>" + name, "<gray>Home <white>#" + (idx + 1), "<gray>XYZ: " + where, "",
                            "<yellow>Left-click to teleport", "<red>Right-click to delete"));
                    inv.setItem(19 + col, Util.item(Material.RED_DYE, "<red>Delete " + name, "<gray>Click to delete this home"));
                } else if (idx < limit) {
                    inv.setItem(10 + col, Util.item(Material.GRAY_BED, "<gray>Empty slot #" + (idx + 1), "<gray>Click to set a home here"));
                    inv.setItem(19 + col, Util.item(Material.GRAY_DYE, "<gray>Set home", "<gray>Saves your current location"));
                } else {
                    inv.setItem(10 + col, Util.item(Material.RED_BED, "<red>Locked slot #" + (idx + 1), "<gray>" + hint));
                    inv.setItem(19 + col, Util.item(Material.RED_STAINED_GLASS_PANE, "<red>Locked", "<gray>" + hint));
                }
            }
            if (page > 0) inv.setItem(30, Util.item(Material.ARROW, "<yellow>Previous page"));
            if (page < pages - 1) inv.setItem(32, Util.item(Material.ARROW, "<yellow>Next page"));
            inv.setItem(31, Util.item(Material.PAPER, "<yellow>Homes: <white>" + d.homes.size() + "<gray>/<white>" + limit, "<gray>Page " + (page + 1) + "/" + pages));
        }

        @Override
        public void click(InventoryClickEvent e) {
            Player p = (Player) e.getWhoClicked();
            PlayerData d = plugin.store.get(owner);
            int s = e.getSlot();
            if (s == 30 && page > 0) { page--; render(); return; }
            if (s == 32) { page++; render(); return; }
            int col = -1;
            boolean dye = false;
            if (s >= 10 && s <= 16) col = s - 10;
            else if (s >= 19 && s <= 25) { col = s - 19; dye = true; }
            if (col < 0) return;
            int idx = page * PER_PAGE + col;
            int limit = plugin.store.limit(d, "homes");
            if (idx < names.size()) {
                String name = names.get(idx);
                if (!dye && e.isLeftClick()) {
                    org.bukkit.Location l = Store.dec(d.homes.get(name));
                    if (l == null) { Util.err(p, "That home's world is missing."); return; }
                    p.closeInventory();
                    Teleports.start(plugin, p, l, name);
                } else {
                    new HomeDelete(plugin, name).open(p);
                }
            } else if (idx < limit) {
                int n = 1;
                while (d.homes.containsKey("home" + n)) n++;
                d.homes.put("home" + n, Store.enc(p.getLocation()));
                Util.ok(p, "Home <white>home" + n + " <green>set.");
                render();
            } else {
                Util.err(p, plugin.getConfig().getString("homes-gui.locked-hint", "Locked"));
            }
        }
    }

    public static class HomeDelete extends Menu {
        private final String home;

        public HomeDelete(SMPCore pl, String home) {
            super(pl);
            this.home = home;
            inv = Bukkit.createInventory(this, 27, Util.c("<dark_gray>Delete home?"));
            border(inv);
            inv.setItem(11, Util.item(Material.LIME_STAINED_GLASS_PANE, "<green>Confirm", "<gray>Permanently delete <white>" + home));
            inv.setItem(13, Util.item(Material.LIGHT_BLUE_DYE, "<aqua>" + home));
            inv.setItem(15, Util.item(Material.RED_STAINED_GLASS_PANE, "<red>Cancel"));
        }

        @Override
        public void click(InventoryClickEvent e) {
            Player p = (Player) e.getWhoClicked();
            int s = e.getSlot();
            if (s == 11) {
                plugin.store.get(p.getUniqueId()).homes.remove(home);
                Util.ok(p, "Home <white>" + home + " <green>deleted.");
                new Homes(plugin, p).open(p);
            } else if (s == 15) {
                new Homes(plugin, p).open(p);
            }
        }
    }

    // ============================== SETTINGS ==============================
    public static class Setting {
        final String name;
        final Material icon;
        final String desc;
        final Function<PlayerData, Boolean> on;
        final Consumer<PlayerData> toggle;
        final Function<PlayerData, String> value;

        Setting(String name, Material icon, String desc, Function<PlayerData, Boolean> on, Consumer<PlayerData> toggle, Function<PlayerData, String> value) {
            this.name = name;
            this.icon = icon;
            this.desc = desc;
            this.on = on;
            this.toggle = toggle;
            this.value = value;
        }
    }

    /** A setting stored as a bit. negative=true means the bit is a "hide/disable" flag (setting is ON while the bit is clear). */
    static Setting flag(String name, Material icon, String desc, int bit, boolean negative) {
        return new Setting(name, icon, desc, d -> negative != d.flag(bit), d -> d.flip(bit), null);
    }

    static List<Setting> settingsFor(String cat) {
        List<Setting> l = new ArrayList<>();
        switch (cat) {
            case "scoreboard" -> {
                l.add(new Setting("Scoreboard", Material.CLOCK, "Show the sidebar on your screen", d -> !d.hideBoard, d -> d.hideBoard = !d.hideBoard, null));
                l.add(flag("Money stat", Material.GOLD_INGOT, "Show your money on the sidebar", PlayerData.HIDE_STAT_MONEY, true));
                l.add(flag("Shards stat", Material.AMETHYST_SHARD, "Show your shards on the sidebar", PlayerData.HIDE_STAT_SHARDS, true));
                l.add(flag("Kills stat", Material.NETHERITE_SWORD, "Show your kills on the sidebar", PlayerData.HIDE_STAT_KILLS, true));
                l.add(flag("Deaths stat", Material.SKELETON_SKULL, "Show your deaths on the sidebar", PlayerData.HIDE_STAT_DEATHS, true));
                l.add(flag("Playtime stat", Material.REPEATER, "Show your playtime on the sidebar", PlayerData.HIDE_STAT_PLAYTIME, true));
                l.add(new Setting("Layout preset", Material.ITEM_FRAME, "Click to cycle Full / Compact / Minimal", d -> true, d -> d.layout = (d.layout + 1) % 3,
                        d -> switch (d.layout) { case 1 -> "Compact"; case 2 -> "Minimal"; default -> "Full"; }));
            }
            case "economy" -> {
                l.add(flag("Show player money", Material.DIAMOND, "Show everyone's money under their name tag", PlayerData.HIDE_MONEY, true));
                l.add(new Setting("Payments", Material.EMERALD, "Let other players /pay you", d -> !d.blockPay, d -> d.blockPay = !d.blockPay, null));
            }
            case "teleport" -> {
                l.add(new Setting("Teleport requests", Material.ENDER_PEARL, "Let players send you /tpa and /tpahere", d -> !d.blockTpa, d -> d.blockTpa = !d.blockTpa, null));
                l.add(flag("Friend auto-TP", Material.COMPASS, "Auto-accept teleport requests from your friends", PlayerData.AUTO_TP, false));
            }
            case "friends" -> {
                l.add(new Setting("Friend requests", Material.WRITABLE_BOOK, "Let players send you friend requests", d -> !d.blockFriends, d -> d.blockFriends = !d.blockFriends, null));
                l.add(flag("Friend notifications", Material.NAME_TAG, "Tell you when a friend joins", PlayerData.NO_FRIEND_NOTIFY, true));
                l.add(flag("Friend auto-TP", Material.LEAD, "Auto-accept teleport requests from your friends", PlayerData.AUTO_TP, false));
            }
            case "chat" -> {
                l.add(flag("Public chat", Material.REDSTONE, "See public chat (private/staff/system messages always show)", PlayerData.HIDE_CHAT, true));
                l.add(flag("Click sounds", Material.NOTE_BLOCK, "Play a sound when you click menus", PlayerData.NO_CLICK, true));
                l.add(flag("Action bar messages", Material.OAK_SIGN, "Parkour timer, AFK block and spawn hints", PlayerData.NO_ACTIONBAR, true));
            }
            default -> {
                l.add(flag("Double jump", Material.FIREWORK_ROCKET, "Press jump again in the air to boost", PlayerData.DOUBLE_JUMP, false));
                l.add(flag("Mob spotting", Material.ENDER_EYE, "Only you see markers above nearby mobs", PlayerData.MOB_SPOT, false));
            }
        }
        return l;
    }

    public static class Settings extends Menu {
        private static final String[] CATS = {"scoreboard", "economy", "teleport", "friends", "chat", "gameplay"};

        public Settings(SMPCore pl, Player p) {
            super(pl);
            inv = Bukkit.createInventory(this, 27, Util.c("<dark_gray>Settings"));
            border(inv);
            inv.setItem(10, Util.item(Material.CLOCK, "<yellow>Scoreboard Settings", "<gray>Sidebar, stats and layout"));
            inv.setItem(11, Util.item(Material.DIAMOND, "<aqua>Economy Settings", "<gray>Money under name tags, payments"));
            inv.setItem(12, Util.item(Material.ENDER_PEARL, "<light_purple>Teleport Settings", "<gray>Teleport requests, friend auto-TP"));
            inv.setItem(13, Util.item(Material.PLAYER_HEAD, "<green>Friends Settings", "<gray>Requests, notifications, auto-TP"));
            inv.setItem(14, Util.item(Material.BELL, "<gold>Chat & Notifications", "<gray>Public chat, sounds, action bar"));
            inv.setItem(15, Util.item(Material.FIREWORK_ROCKET, "<red>Gameplay", "<gray>Double jump, mob spotting"));
            inv.setItem(16, Util.item(Material.RECOVERY_COMPASS, "<white>Restore Defaults", "<gray>Reset every setting", "<red>Click to reset"));
            inv.setItem(22, Util.item(Material.BOOK, "<yellow>Information", "<gray>Every setting is saved per player", "<gray>and applies only to you."));
        }

        @Override
        public void click(InventoryClickEvent e) {
            Player p = (Player) e.getWhoClicked();
            int s = e.getSlot();
            if (s >= 10 && s <= 15) {
                new SettingsPage(plugin, p, CATS[s - 10]).open(p);
            } else if (s == 16) {
                PlayerData d = plugin.store.get(p.getUniqueId());
                d.settings = 0;
                d.layout = 0;
                d.hideBoard = false;
                d.blockTpa = false;
                d.blockPay = false;
                d.blockFriends = false;
                plugin.extras.refresh(p);
                Util.ok(p, "All settings restored to their defaults.");
            }
        }
    }

    public static class SettingsPage extends Menu {
        private final UUID owner;
        private final List<Setting> list;

        public SettingsPage(SMPCore pl, Player p, String cat) {
            super(pl);
            owner = p.getUniqueId();
            list = settingsFor(cat);
            inv = Bukkit.createInventory(this, 27, Util.c("<dark_gray>Settings - " + Util.pretty(cat)));
            render();
        }

        private void render() {
            PlayerData d = plugin.store.get(owner);
            border(inv);
            for (int i = 0; i < list.size() && i < 7; i++) {
                Setting s = list.get(i);
                boolean on = s.on.apply(d);
                String val = s.value == null ? null : s.value.apply(d);
                inv.setItem(10 + i, Util.item(s.icon, (on ? "<green>" : "<red>") + s.name, "<gray>" + s.desc, "",
                        val != null ? "<gray>Mode: <white>" + val : (on ? "<green>ENABLED" : "<red>DISABLED"),
                        "<yellow>Click to " + (val != null ? "change" : "toggle")));
                inv.setItem(19 + i, Util.item(on ? Material.LIME_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE,
                        val != null ? "<green>" + val : (on ? "<green>ON" : "<red>OFF")));
            }
            inv.setItem(22, Util.item(Material.ARROW, "<yellow>Back", "<gray>Return to the main settings page"));
        }

        @Override
        public void click(InventoryClickEvent e) {
            Player p = (Player) e.getWhoClicked();
            int s = e.getSlot();
            if (s == 22) { new Settings(plugin, p).open(p); return; }
            int idx = s >= 10 && s <= 16 ? s - 10 : s >= 19 && s <= 25 ? s - 19 : -1;
            if (idx < 0 || idx >= list.size()) return;
            PlayerData d = plugin.store.get(owner);
            list.get(idx).toggle.accept(d);
            plugin.extras.refresh(p);
            render();
        }
    }

    // ============================== FRIENDS ==============================
    public static class Friends extends Menu {
        private final UUID owner;
        private int tab;
        private int page = 0;
        private final List<UUID> shown = new ArrayList<>();

        public Friends(SMPCore pl, Player p, int tab) {
            super(pl);
            owner = p.getUniqueId();
            this.tab = tab;
            inv = Bukkit.createInventory(this, 54, Util.c("<dark_gray>Friends"));
            render();
        }

        private void collect(PlayerData d) {
            shown.clear();
            switch (tab) {
                case 0 -> {
                    List<UUID> on = new ArrayList<>();
                    List<UUID> off = new ArrayList<>();
                    for (UUID f : d.friends) (Bukkit.getPlayer(f) != null ? on : off).add(f);
                    shown.addAll(on);
                    shown.addAll(off);
                }
                case 1 -> shown.addAll(d.requests);
                case 2 -> {
                    for (PlayerData x : plugin.store.players.values()) if (x.requests.contains(owner)) shown.add(x.id);
                }
                default -> {
                    for (Player o : Bukkit.getOnlinePlayers()) {
                        if (!o.getUniqueId().equals(owner) && !d.friends.contains(o.getUniqueId())) shown.add(o.getUniqueId());
                    }
                }
            }
        }

        private ItemStack head(UUID id) {
            PlayerData f = plugin.store.players.get(id);
            String name = f == null || f.name == null ? "Unknown" : f.name;
            boolean online = Bukkit.getPlayer(id) != null;
            List<Component> lore = new ArrayList<>();
            lore.add(Util.c(online ? "<green>● Online" : "<gray>● Offline"));
            lore.add(Util.c(""));
            switch (tab) {
                case 0 -> { lore.add(Util.c("<yellow>Left-click: send /tpa")); lore.add(Util.c("<red>Right-click: remove friend")); }
                case 1 -> { lore.add(Util.c("<green>Left-click: accept")); lore.add(Util.c("<red>Right-click: deny")); }
                case 2 -> lore.add(Util.c("<red>Click: cancel request"));
                default -> lore.add(Util.c("<green>Click: send friend request"));
            }
            ItemStack it = new ItemStack(Material.PLAYER_HEAD);
            it.editMeta(SkullMeta.class, sm -> {
                sm.setOwningPlayer(Bukkit.getOfflinePlayer(id));
                sm.displayName(Util.c((online ? "<green>" : "<gray>") + name));
                sm.lore(lore);
            });
            return it;
        }

        private void render() {
            PlayerData d = plugin.store.get(owner);
            collect(d);
            inv.clear();
            int pages = Math.max(1, (shown.size() + 35) / 36);
            if (page >= pages) page = pages - 1;
            if (page < 0) page = 0;
            for (int i = 0; i < 9; i++) inv.setItem(i, pane());
            inv.setItem(2, Util.item(Material.PLAYER_HEAD, (tab == 0 ? "<green>" : "<gray>") + "Friends (" + d.friends.size() + ")", "<gray>Your friends list"));
            inv.setItem(3, Util.item(Material.WRITABLE_BOOK, (tab == 1 ? "<green>" : "<gray>") + "Incoming requests (" + d.requests.size() + ")", "<gray>Accept or deny"));
            inv.setItem(4, Util.item(Material.PAPER, (tab == 2 ? "<green>" : "<gray>") + "Outgoing requests", "<gray>Requests you sent"));
            inv.setItem(5, Util.item(Material.EMERALD, (tab == 3 ? "<green>" : "<gray>") + "Add friend", "<gray>Online players you can add"));
            for (int i = 0; i < 36; i++) {
                int idx = page * 36 + i;
                if (idx >= shown.size()) break;
                inv.setItem(9 + i, head(shown.get(idx)));
            }
            for (int i = 45; i < 54; i++) inv.setItem(i, pane());
            if (page > 0) inv.setItem(45, Util.item(Material.ARROW, "<yellow>Previous page"));
            if (page < pages - 1) inv.setItem(53, Util.item(Material.ARROW, "<yellow>Next page"));
            inv.setItem(47, Util.item(Material.COMPARATOR, "<yellow>Friend settings", "<gray>Auto-TP, notifications, requests"));
            inv.setItem(49, Util.item(Material.BARRIER, "<red>Close"));
            inv.setItem(51, Util.item(Material.OAK_SIGN, "<yellow>Add by name", "<white>/friend add [name]", "<gray>Page " + (page + 1) + "/" + pages));
        }

        @Override
        public void click(InventoryClickEvent e) {
            Player p = (Player) e.getWhoClicked();
            int s = e.getSlot();
            if (s >= 2 && s <= 5) { tab = s - 2; page = 0; render(); return; }
            if (s == 49) { p.closeInventory(); return; }
            if (s == 47) { new SettingsPage(plugin, p, "friends").open(p); return; }
            if (s == 45 && page > 0) { page--; render(); return; }
            if (s == 53) { page++; render(); return; }
            if (s < 9 || s >= 45) return;
            int idx = page * 36 + (s - 9);
            if (idx >= shown.size()) return;
            UUID id = shown.get(idx);
            PlayerData f = plugin.store.players.get(id);
            if (f == null || f.name == null) return;
            String name = f.name;
            switch (tab) {
                case 0 -> {
                    if (e.isRightClick()) p.performCommand("friend remove " + name);
                    else { p.closeInventory(); p.performCommand("tpa " + name); return; }
                }
                case 1 -> p.performCommand((e.isRightClick() ? "friend deny " : "friend accept ") + name);
                case 2 -> { f.requests.remove(owner); Util.info(p, "Cancelled your request to " + name + "."); }
                default -> p.performCommand("friend add " + name);
            }
            render();
        }
    }

    // ============================== RTP ==============================
    public static class RtpMenu extends Menu {
        public RtpMenu(SMPCore pl) {
            super(pl);
            inv = Bukkit.createInventory(this, 27, Util.c("<dark_gray>Random Teleport"));
            border(inv);
            inv.setItem(11, Util.item(Material.GRASS_BLOCK, "<green>Overworld", "<gray>Click to teleport randomly"));
            inv.setItem(13, Util.item(Material.NETHERRACK, "<red>Nether", "<gray>Click to teleport randomly"));
            inv.setItem(15, Util.item(Material.END_STONE, "<light_purple>The End", "<gray>Click to teleport randomly"));
        }

        @Override
        public void click(InventoryClickEvent e) {
            Player p = (Player) e.getWhoClicked();
            org.bukkit.World.Environment env = switch (e.getSlot()) {
                case 11 -> org.bukkit.World.Environment.NORMAL;
                case 13 -> org.bukkit.World.Environment.NETHER;
                case 15 -> org.bukkit.World.Environment.THE_END;
                default -> null;
            };
            if (env == null) return;
            p.closeInventory();
            Rtp.go(plugin, p, env, false);
        }
    }

    // ============================== DOUBLE ENDER CHEST ==============================
    public static class EnderChest extends Menu {
        private final PlayerData owner;

        public EnderChest(SMPCore pl, Player p) {
            super(pl);
            owner = pl.store.get(p.getUniqueId());
            inv = Bukkit.createInventory(this, 54, Util.c("<dark_gray>Ender Chest"));
            inv.setContents(owner.ender.clone());
        }

        @Override public boolean allowPlace() { return true; }

        @Override public void click(InventoryClickEvent e) {}

        @Override
        public void close(InventoryCloseEvent e) { shutdown((Player) e.getPlayer()); }

        @Override
        public void shutdown(Player p) {
            ItemStack[] c = inv.getContents();
            for (int i = 0; i < 54; i++) owner.ender[i] = i < c.length ? c[i] : null;
        }
    }

    // ============================== MANNEQUIN PICKER ==============================
    public static class MannequinMenu extends Menu {
        public MannequinMenu(SMPCore pl) {
            super(pl);
            inv = Bukkit.createInventory(this, 27, Util.c("<dark_gray>Mannequins - click to get one"));
            border(inv);
            for (int i = 0; i < Mannequins.ACTIONS.size() && i < 14; i++) {
                String a = Mannequins.ACTIONS.get(i);
                inv.setItem(gridSlot(i), Util.item(icon(a), "<gold>" + Mannequins.label(a), "<gray>Click to get a placeable mannequin"));
            }
        }

        private static Material icon(String a) {
            return switch (a) {
                case "shop" -> Material.EMERALD;
                case "sell" -> Material.GOLD_INGOT;
                case "ah" -> Material.CLOCK;
                case "orders" -> Material.WRITABLE_BOOK;
                case "rtp" -> Material.ENDER_PEARL;
                case "tp" -> Material.COMPASS;
                case "pay" -> Material.GOLD_NUGGET;
                case "settings" -> Material.COMPARATOR;
                case "homes" -> Material.RED_BED;
                default -> Material.AMETHYST_SHARD;
            };
        }

        @Override
        public void click(InventoryClickEvent e) {
            Player p = (Player) e.getWhoClicked();
            if (!p.isOp()) return;
            for (int i = 0; i < Mannequins.ACTIONS.size() && i < 14; i++) {
                if (gridSlot(i) != e.getSlot()) continue;
                String a = Mannequins.ACTIONS.get(i);
                plugin.store.give(p, plugin.mannequins.createItem(a));
                Util.ok(p, "Got a <white>" + Mannequins.label(a) + "<green> mannequin. Right-click a block to place it.");
            }
        }
    }

    // ============================== STAFF ==============================
    public static class StaffMain extends Menu {
        public StaffMain(SMPCore pl) {
            super(pl);
            inv = Bukkit.createInventory(this, 27, Util.c("<dark_gray>Staff Panel"));
            border(inv);
            inv.setItem(11, Util.item(Material.ENDER_PEARL, "<green>Go to spawn", "<gray>Teleports you to /spawn"));
            inv.setItem(13, Util.item(Material.PLAYER_HEAD, "<aqua>Players", "<gray>Pick a player to stash/ban/kick/mute/freeze/tp"));
            inv.setItem(15, Util.item(Material.BOOK, "<yellow>Commands",
                    "<white>/staff spawn", "<white>/staff stash [player]", "<white>/staff ban [player] (reason)",
                    "<white>/staff unban [player]", "<white>/staff kick [player]", "<white>/staff mute [player]",
                    "<white>/staff freeze [player]", "<white>/staff tp [player]"));
        }

        @Override
        public void click(InventoryClickEvent e) {
            Player p = (Player) e.getWhoClicked();
            int s = e.getSlot();
            if (s == 11) { plugin.staff.spawn(p); p.closeInventory(); }
            else if (s == 13) new StaffPlayers(plugin).open(p);
        }
    }

    public static class StaffPlayers extends Menu {
        private final List<String> names = new ArrayList<>();

        public StaffPlayers(SMPCore pl) {
            super(pl);
            inv = Bukkit.createInventory(this, 54, Util.c("<dark_gray>Staff - Players"));
            for (Player t : Bukkit.getOnlinePlayers()) {
                if (names.size() >= 45) break;
                ItemStack head = new ItemStack(Material.PLAYER_HEAD);
                head.editMeta(SkullMeta.class, sm -> {
                    sm.setOwningPlayer(t);
                    sm.displayName(Util.c("<aqua>" + t.getName()));
                    sm.lore(List.of(Util.c("<gray>Click for actions")));
                });
                inv.setItem(names.size(), head);
                names.add(t.getName());
            }
            for (int i = 45; i < 54; i++) inv.setItem(i, pane());
            inv.setItem(49, Util.item(Material.ARROW, "<yellow>Back"));
        }

        @Override
        public void click(InventoryClickEvent e) {
            Player p = (Player) e.getWhoClicked();
            int s = e.getSlot();
            if (s == 49) new StaffMain(plugin).open(p);
            else if (s < names.size()) new StaffActions(plugin, names.get(s)).open(p);
        }
    }

    public static class StaffActions extends Menu {
        private final String target;

        public StaffActions(SMPCore pl, String target) {
            super(pl);
            this.target = target;
            inv = Bukkit.createInventory(this, 27, Util.c("<dark_gray>Staff - " + target));
            border(inv);
            inv.setItem(10, Util.item(Material.ENDER_PEARL, "<green>Teleport to " + target));
            inv.setItem(11, Util.item(Material.CHEST, "<yellow>View stash"));
            inv.setItem(12, Util.item(Material.PACKED_ICE, "<aqua>Freeze / unfreeze"));
            inv.setItem(13, Util.item(Material.PAPER, "<gold>Mute / unmute"));
            inv.setItem(14, Util.item(Material.LEATHER_BOOTS, "<red>Kick"));
            inv.setItem(15, Util.item(Material.BARRIER, "<dark_red>Ban (permanent)", "<gray>For a custom reason use", "<white>/staff ban [player] (reason)"));
            inv.setItem(22, Util.item(Material.ARROW, "<yellow>Back"));
        }

        @Override
        public void click(InventoryClickEvent e) {
            Player p = (Player) e.getWhoClicked();
            Staff st = plugin.staff;
            switch (e.getSlot()) {
                case 10 -> st.tp(p, target);
                case 11 -> st.stash(p, target);
                case 12 -> st.freeze(p, target);
                case 13 -> st.mute(p, target);
                case 14 -> st.kick(p, target, "Kicked by staff");
                case 15 -> { st.ban(p, target, "Banned by staff"); p.closeInventory(); }
                case 22 -> new StaffPlayers(plugin).open(p);
                default -> { }
            }
        }
    }
}
