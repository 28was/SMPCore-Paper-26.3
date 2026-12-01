package dev.smpcore;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** All data + economy + auction/order logic. Saved to plugins/SMPCore/data.yml */
public class Store {
    public static class Listing {
        public int id; public UUID seller; public String sellerName; public ItemStack item; public double price; public long expires;
    }

    public static class Order {
        public int id; public UUID owner; public String ownerName; public Material mat; public int amount, filled; public double price;
    }

    public static class SpawnerData {
        public UUID world; public int x, y, z; public String type; public int stack = 1; public UUID owner;
        public final Map<Material, Long> items = new LinkedHashMap<>();
        public String key() { return Store.key(world, x, y, z); }
        public long stored() { long t = 0; for (long v : items.values()) t += v; return t; }
    }

    public static String key(UUID w, int x, int y, int z) { return w + ":" + x + ":" + y + ":" + z; }

    private final SMPCore pl;
    private final File file;
    public final Map<UUID, PlayerData> players = new ConcurrentHashMap<>();
    public final Map<String, UUID> names = new ConcurrentHashMap<>();
    public final Map<Integer, Listing> listings = new TreeMap<>();
    public final Map<Integer, Order> orders = new TreeMap<>();
    public final Map<String, SpawnerData> spawners = new HashMap<>();
    public final Map<Material, Double> sellPrices = new HashMap<>();
    public final Map<String, String> specials = new HashMap<>();     // block key -> special block type
    public final Map<String, String> warps = new TreeMap<>();        // warp name -> encoded location
    public final Map<UUID, Location> back = new ConcurrentHashMap<>(); // for /back (not saved)
    public String spawn;
    public int nextListing = 1, nextOrder = 1;

    public Store(SMPCore pl) {
        this.pl = pl;
        this.file = new File(pl.getDataFolder(), "data.yml");
    }

    // ---------- players ----------
    public PlayerData get(UUID id) { return players.computeIfAbsent(id, PlayerData::new); }

    public PlayerData find(String name) {
        UUID u = names.get(name.toLowerCase(Locale.ROOT));
        return u == null ? null : players.get(u);
    }

    public void index(PlayerData d) { if (d.name != null) names.put(d.name.toLowerCase(Locale.ROOT), d.id); }

    public int limit(PlayerData d, String what) {
        String base = d.tier >= 1 && d.tier <= 3 ? "limits.tier" + d.tier + "." : "limits.default.";
        return pl.getConfig().getInt(base + what, pl.getConfig().getInt("limits.default." + what, 3));
    }

    public int listingCount(UUID id) { int n = 0; for (Listing l : listings.values()) if (l.seller.equals(id)) n++; return n; }
    public int orderCount(UUID id) { int n = 0; for (Order o : orders.values()) if (o.owner.equals(id)) n++; return n; }

    // ---------- economy ----------
    public boolean withdraw(UUID id, double amt) {
        PlayerData d = get(id);
        if (d.balance + 1e-9 < amt) return false;
        d.balance = Util.round2(d.balance - amt);
        return true;
    }

    public void deposit(UUID id, double amt) { PlayerData d = get(id); d.balance = Util.round2(d.balance + amt); }

    // ---------- items ----------
    public void give(Player p, ItemStack it) {
        Map<Integer, ItemStack> left = p.getInventory().addItem(it);
        if (!left.isEmpty()) {
            for (ItemStack l : left.values()) get(p.getUniqueId()).stash.add(l);
            Util.info(p, "<yellow>Your inventory was full - the rest went to <white>/stash<yellow>.");
        }
    }

    public void addStash(UUID id, ItemStack it) {
        int left = it.getAmount();
        int max = Math.max(1, it.getMaxStackSize());
        while (left > 0) {
            int n = Math.min(left, max);
            ItemStack c = it.clone();
            c.setAmount(n);
            get(id).stash.add(c);
            left -= n;
        }
    }

    /** Removes up to max plain (no-meta) items of a type from the player's inventory. */
    public int take(Player p, Material m, int max) {
        int taken = 0;
        ItemStack[] c = p.getInventory().getStorageContents();
        for (int i = 0; i < c.length && taken < max; i++) {
            ItemStack it = c[i];
            if (it == null || it.getType() != m || it.hasItemMeta()) continue;
            int n = Math.min(it.getAmount(), max - taken);
            taken += n;
            if (n >= it.getAmount()) c[i] = null; else it.setAmount(it.getAmount() - n);
        }
        p.getInventory().setStorageContents(c);
        return taken;
    }

    public void reloadPrices() {
        sellPrices.clear();
        ConfigurationSection cats = pl.getConfig().getConfigurationSection("shop.categories");
        if (cats != null) {
            for (String c : cats.getKeys(false)) {
                ConfigurationSection items = cats.getConfigurationSection(c + ".items");
                if (items == null) continue;
                for (String k : items.getKeys(false)) {
                    Material m = Material.matchMaterial(k);
                    double sell = items.getDouble(k + ".sell", 0);
                    if (m != null && sell > 0) sellPrices.put(m, sell);
                }
            }
        }
        ConfigurationSection extra = pl.getConfig().getConfigurationSection("sell-prices");
        if (extra != null) {
            for (String k : extra.getKeys(false)) {
                Material m = Material.matchMaterial(k);
                if (m != null) sellPrices.put(m, extra.getDouble(k));
            }
        }
    }

    // ---------- selling ----------
    /** Price per item for /sell. Explicit price, else sell.default-price. 0 = cannot be sold. */
    public double materialPrice(Material m) {
        Double p = sellPrices.get(m);
        return p != null ? p : pl.getConfig().getDouble("sell.default-price", 1.0);
    }

    /** Price per item for /sell. 0 = this exact stack cannot be sold. */
    public double unitPrice(ItemStack it) {
        if (it == null || it.getType().isAir()) return 0;
        if (pl.spawners.typeOf(it) != null || pl.tools.kindOf(it) != null) return 0; // special items are never sold
        if (!pl.getConfig().getBoolean("sell.shard-items-sellable", false) && pl.tools.isNoSell(it)) return 0;
        if (hasContents(it)) return 0; // never delete what's inside shulker boxes / bundles
        return materialPrice(it.getType());
    }

    private boolean hasContents(ItemStack it) {
        if (!it.hasItemMeta()) return false;
        ItemMeta m = it.getItemMeta();
        if (m instanceof BundleMeta b && b.hasItems()) return true;
        if (m instanceof BlockStateMeta bs && bs.getBlockState() instanceof Container c) return !c.getInventory().isEmpty();
        return false;
    }

    // ---------- locations ----------
    public static String enc(Location l) {
        return l.getWorld().getUID() + ";" + l.getX() + ";" + l.getY() + ";" + l.getZ() + ";" + l.getYaw() + ";" + l.getPitch();
    }

    public static Location dec(String s) {
        try {
            String[] p = s.split(";");
            World w = Bukkit.getWorld(UUID.fromString(p[0]));
            if (w == null) return null;
            return new Location(w, Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                    Float.parseFloat(p[4]), Float.parseFloat(p[5]));
        } catch (Exception e) {
            return null;
        }
    }

    public Location spawnLocation() {
        Location l = spawn == null ? null : dec(spawn);
        return l != null ? l : Bukkit.getWorlds().get(0).getSpawnLocation();
    }

    // ---------- auction ----------
    public void buyListing(Player p, Listing l) {
        if (!listings.containsKey(l.id)) { Util.err(p, "That listing no longer exists."); return; }
        if (l.seller.equals(p.getUniqueId())) {
            listings.remove(l.id);
            give(p, l.item.clone());
            Util.ok(p, "Listing cancelled - item returned.");
            return;
        }
        if (!withdraw(p.getUniqueId(), l.price)) {
            Util.err(p, "You need " + Util.money(l.price) + " to buy that.");
            return;
        }
        listings.remove(l.id);
        double tax = l.price * pl.getConfig().getDouble("auction.tax-percent", 0) / 100.0;
        deposit(l.seller, l.price - tax);
        give(p, l.item.clone());
        Util.ok(p, "Bought <white>" + Util.name(l.item) + " <green>for " + Util.money(l.price) + ".");
        Player s = Bukkit.getPlayer(l.seller);
        if (s != null) Util.ok(s, "<white>" + p.getName() + " <green>bought your " + Util.name(l.item) + " for " + Util.money(l.price - tax) + ".");
    }

    public void expire() {
        long now = System.currentTimeMillis();
        Iterator<Listing> it = listings.values().iterator();
        while (it.hasNext()) {
            Listing l = it.next();
            if (l.expires > now) continue;
            it.remove();
            addStash(l.seller, l.item.clone());
            Player s = Bukkit.getPlayer(l.seller);
            if (s != null) Util.info(s, "<yellow>Your listing of " + Util.name(l.item) + " expired - collect it with <white>/stash<yellow>.");
        }
    }

    // ---------- orders ----------
    public void fillOrder(Player p, Order o) {
        if (!orders.containsKey(o.id)) { Util.err(p, "That order no longer exists."); return; }
        if (o.owner.equals(p.getUniqueId())) {
            orders.remove(o.id);
            double refund = Util.round2((o.amount - o.filled) * o.price);
            deposit(o.owner, refund);
            Util.ok(p, "Order cancelled. Refunded <white>" + Util.money(refund) + "<green>. Items already delivered are in <white>/stash<green>.");
            return;
        }
        int need = o.amount - o.filled;
        int got = take(p, o.mat, need);
        if (got <= 0) { Util.err(p, "You don't have any plain " + Util.pretty(o.mat.name()) + " to deliver."); return; }
        double pay = Util.round2(got * o.price);
        o.filled += got;
        deposit(p.getUniqueId(), pay);
        addStash(o.owner, new ItemStack(o.mat, got));
        if (o.filled >= o.amount) orders.remove(o.id);
        Util.ok(p, "Delivered <white>" + got + "x " + Util.pretty(o.mat.name()) + " <green>and earned " + Util.money(pay) + ".");
        Player ow = Bukkit.getPlayer(o.owner);
        if (ow != null) Util.info(ow, "<white>" + p.getName() + " <gray>filled " + got + "x " + Util.pretty(o.mat.name()) + " of your order. Collect with <white>/stash<gray>.");
    }

    // ---------- persistence ----------
    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("spawn", spawn);
        y.set("next-listing", nextListing);
        y.set("next-order", nextOrder);
        saveExtras(y);
        for (PlayerData d : players.values()) {
            String b = "players." + d.id + ".";
            y.set(b + "name", d.name);
            y.set(b + "balance", d.balance);
            y.set(b + "shards", d.shards);
            y.set(b + "tier", d.tier);
            y.set(b + "rank", d.rank.name());
            y.set(b + "shard-minutes", d.shardMinutes);
            y.set(b + "kills", d.kills);
            y.set(b + "deaths", d.deaths);
            y.set(b + "play-minutes", d.playMinutes);
            y.set(b + "muted", d.muted);
            y.set(b + "hide-board", d.hideBoard);
            y.set(b + "block-tpa", d.blockTpa);
            y.set(b + "block-pay", d.blockPay);
            y.set(b + "block-friends", d.blockFriends);
            y.set(b + "kit-uses", d.kitUses);
            y.set(b + "parkour-best", d.parkourBest);
            y.set(b + "settings", d.settings);
            y.set(b + "layout", d.layout);
            List<String> en = new ArrayList<>();
            for (ItemStack eit : d.ender) en.add(eit == null || eit.getType().isAir() ? "" : Util.itemToB64(eit));
            y.set(b + "ender", en);
            for (Map.Entry<String, String> h : d.homes.entrySet()) y.set(b + "homes." + h.getKey(), h.getValue());
            List<String> f = new ArrayList<>(), r = new ArrayList<>(), s = new ArrayList<>();
            for (UUID u : d.friends) f.add(u.toString());
            for (UUID u : d.requests) r.add(u.toString());
            for (ItemStack it : d.stash) s.add(Util.itemToB64(it));
            y.set(b + "friends", f);
            y.set(b + "requests", r);
            y.set(b + "stash", s);
        }
        for (Listing l : listings.values()) {
            String b = "listings." + l.id + ".";
            y.set(b + "seller", l.seller.toString());
            y.set(b + "seller-name", l.sellerName);
            y.set(b + "item", Util.itemToB64(l.item));
            y.set(b + "price", l.price);
            y.set(b + "expires", l.expires);
        }
        for (Order o : orders.values()) {
            String b = "orders." + o.id + ".";
            y.set(b + "owner", o.owner.toString());
            y.set(b + "owner-name", o.ownerName);
            y.set(b + "material", o.mat.name());
            y.set(b + "amount", o.amount);
            y.set(b + "filled", o.filled);
            y.set(b + "price", o.price);
        }
        int i = 0;
        for (SpawnerData sd : spawners.values()) {
            String b = "spawners." + (i++) + ".";
            y.set(b + "world", sd.world.toString());
            y.set(b + "x", sd.x);
            y.set(b + "y", sd.y);
            y.set(b + "z", sd.z);
            y.set(b + "type", sd.type);
            y.set(b + "stack", sd.stack);
            y.set(b + "owner", sd.owner == null ? null : sd.owner.toString());
            for (Map.Entry<Material, Long> e : sd.items.entrySet()) y.set(b + "items." + e.getKey().name(), e.getValue());
        }
        try {
            pl.getDataFolder().mkdirs();
            File tmp = new File(pl.getDataFolder(), "data.yml.tmp");
            y.save(tmp);
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            pl.getLogger().severe("Could not save data.yml: " + ex.getMessage());
        }
    }

    private void saveExtras(YamlConfiguration y) {
        List<String> sp = new ArrayList<>();
        for (Map.Entry<String, String> e : specials.entrySet()) sp.add(e.getValue() + "|" + e.getKey());
        y.set("specials", sp);
        for (Map.Entry<String, String> w : warps.entrySet()) y.set("warps." + w.getKey(), w.getValue());
    }

    private void loadExtras(YamlConfiguration y) {
        for (String line : y.getStringList("specials")) {
            int i = line.indexOf('|');
            if (i > 0) specials.put(line.substring(i + 1), line.substring(0, i));
        }
        ConfigurationSection w = y.getConfigurationSection("warps");
        if (w != null) for (String k : w.getKeys(false)) warps.put(k, w.getString(k));
    }

    public void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        spawn = y.getString("spawn");
        nextListing = y.getInt("next-listing", 1);
        nextOrder = y.getInt("next-order", 1);
        loadExtras(y);

        ConfigurationSection ps = y.getConfigurationSection("players");
        if (ps != null) for (String k : ps.getKeys(false)) {
            try {
                ConfigurationSection s = ps.getConfigurationSection(k);
                PlayerData d = new PlayerData(UUID.fromString(k));
                d.name = s.getString("name");
                d.balance = s.getDouble("balance");
                d.shards = s.getLong("shards");
                d.tier = s.getInt("tier");
                Rank r = Rank.parse(s.getString("rank"));
                d.rank = r == null ? Rank.DEFAULT : r;
                d.shardMinutes = s.getInt("shard-minutes");
                d.kills = s.getInt("kills");
                d.deaths = s.getInt("deaths");
                d.playMinutes = s.getLong("play-minutes");
                d.muted = s.getBoolean("muted");
                d.hideBoard = s.getBoolean("hide-board");
                d.blockTpa = s.getBoolean("block-tpa");
                d.blockPay = s.getBoolean("block-pay");
                d.blockFriends = s.getBoolean("block-friends");
                d.kitUses = s.getInt("kit-uses");
                d.parkourBest = s.getLong("parkour-best");
                d.settings = s.getInt("settings");
                d.layout = s.getInt("layout");
                List<String> en = s.getStringList("ender");
                for (int ei = 0; ei < en.size() && ei < 54; ei++) if (!en.get(ei).isEmpty()) d.ender[ei] = Util.itemFromB64(en.get(ei));
                ConfigurationSection h = s.getConfigurationSection("homes");
                if (h != null) for (String hn : h.getKeys(false)) d.homes.put(hn, h.getString(hn));
                for (String f : s.getStringList("friends")) d.friends.add(UUID.fromString(f));
                for (String f : s.getStringList("requests")) d.requests.add(UUID.fromString(f));
                for (String it : s.getStringList("stash")) d.stash.add(Util.itemFromB64(it));
                players.put(d.id, d);
                index(d);
            } catch (Exception ex) {
                pl.getLogger().warning("Skipped bad player entry " + k + ": " + ex.getMessage());
            }
        }

        ConfigurationSection ls = y.getConfigurationSection("listings");
        if (ls != null) for (String k : ls.getKeys(false)) {
            try {
                ConfigurationSection s = ls.getConfigurationSection(k);
                Listing l = new Listing();
                l.id = Integer.parseInt(k);
                l.seller = UUID.fromString(s.getString("seller"));
                l.sellerName = s.getString("seller-name", "?");
                l.item = Util.itemFromB64(s.getString("item"));
                l.price = s.getDouble("price");
                l.expires = s.getLong("expires");
                listings.put(l.id, l);
            } catch (Exception ex) {
                pl.getLogger().warning("Skipped bad listing " + k);
            }
        }

        ConfigurationSection os = y.getConfigurationSection("orders");
        if (os != null) for (String k : os.getKeys(false)) {
            try {
                ConfigurationSection s = os.getConfigurationSection(k);
                Order o = new Order();
                o.id = Integer.parseInt(k);
                o.owner = UUID.fromString(s.getString("owner"));
                o.ownerName = s.getString("owner-name", "?");
                o.mat = Material.matchMaterial(s.getString("material"));
                o.amount = s.getInt("amount");
                o.filled = s.getInt("filled");
                o.price = s.getDouble("price");
                if (o.mat != null) orders.put(o.id, o);
            } catch (Exception ex) {
                pl.getLogger().warning("Skipped bad order " + k);
            }
        }

        ConfigurationSection ss = y.getConfigurationSection("spawners");
        if (ss != null) for (String k : ss.getKeys(false)) {
            try {
                ConfigurationSection s = ss.getConfigurationSection(k);
                SpawnerData sd = new SpawnerData();
                sd.world = UUID.fromString(s.getString("world"));
                sd.x = s.getInt("x");
                sd.y = s.getInt("y");
                sd.z = s.getInt("z");
                sd.type = s.getString("type");
                sd.stack = Math.max(1, s.getInt("stack", 1));
                String ow = s.getString("owner");
                sd.owner = ow == null ? null : UUID.fromString(ow);
                ConfigurationSection it = s.getConfigurationSection("items");
                if (it != null) for (String mk : it.getKeys(false)) {
                    Material m = Material.matchMaterial(mk);
                    if (m != null) sd.items.put(m, it.getLong(mk));
                }
                spawners.put(sd.key(), sd);
            } catch (Exception ex) {
                pl.getLogger().warning("Skipped bad spawner " + k);
            }
        }
    }
}
