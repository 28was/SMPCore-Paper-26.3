package dev.smpcore;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.*;

public class Commands implements CommandExecutor, TabCompleter {
    private final SMPCore pl;
    private final Store st;

    public Commands(SMPCore pl) {
        this.pl = pl;
        this.st = pl.store;
    }

    private Player player(CommandSender s) {
        if (s instanceof Player p) return p;
        Util.err(s, "Only players can use this command.");
        return null;
    }

    private boolean op(CommandSender s) {
        if (s.isOp()) return true;
        Util.err(s, "Only operators can use this command.");
        return false;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        switch (cmd.getName().toLowerCase(Locale.ROOT)) {
            case "balance" -> balance(s, a);
            case "pay" -> pay(s, a);
            case "sethome" -> sethome(s, a);
            case "home" -> home(s, a);
            case "delhome" -> delhome(s, a);
            case "homes" -> homes(s);
            case "shop" -> { Player p = player(s); if (p != null) new Menus.ShopHome(pl).open(p); }
            case "sell" -> sell(s, a);
            case "auction" -> auction(s, a);
            case "order" -> order(s, a);
            case "stash" -> { Player p = player(s); if (p != null) new Menus.Stash(pl, st.get(p.getUniqueId()), false).open(p); }
            case "friend" -> friend(s, a);
            case "friends" -> { Player p = player(s); if (p != null) new Menus.Friends(pl, p, 0).open(p); }
            case "staff" -> staff(s, a);
            case "rank" -> rank(s, a);
            case "shards" -> shards(s);
            case "shardshop" -> { Player p = player(s); if (p != null) new Menus.ShardShop(pl, p).open(p); }
            case "add" -> add(s, a);
            case "eokd+" -> was(s, 1, a);
            case "eokd++" -> was(s, 2, a);
            case "eokd+++" -> was(s, 3, a);
            case "eokd" -> wasAdmin(s, a);
            case "spawner" -> spawner(s, a);
            case "spawn" -> { Player p = player(s); if (p != null) { p.teleportAsync(st.spawnLocation()); Util.ok(p, "Teleporting to spawn."); } }
            case "setspawn" -> setspawn(s);
            case "eco" -> eco(s, a);
            case "smpcore" -> reload(s);
            case "tpa" -> tpa(s, a, false);
            case "tpahere" -> tpa(s, a, true);
            case "tpaccept" -> tpaccept(s);
            case "tpdeny" -> tpdeny(s);
            case "rtp" -> { Player p = player(s); if (p != null) new Menus.RtpMenu(pl).open(p); }
            case "rtpq" -> { Player p = player(s); if (p != null) Rtp.go(pl, p, World.Environment.NORMAL, true); }
            case "settings" -> { Player p = player(s); if (p != null) new Menus.Settings(pl, p).open(p); }
            case "enderchest" -> { Player p = player(s); if (p != null) new Menus.EnderChest(pl, p).open(p); }
            case "mannequin" -> mannequin(s, a);
            case "worth" -> worth(s);
            case "kit" -> kit(s, a);
            case "spawnstash" -> spawnstash(s);
            case "checkpoint" -> { Player p = player(s); if (p != null && !pl.special.teleportToCheckpoint(p)) Util.err(p, "You're not in a parkour run. Step on a start plate first."); }
            case "parkour" -> parkour(s, a);
            case "specialblock" -> specialblock(s, a);
            case "baltop" -> baltop(s);
            case "back" -> back(s);
            case "warp" -> warp(s, a);
            case "warps" -> warps(s);
            case "setwarp" -> setwarp(s, a);
            case "delwarp" -> delwarp(s, a);
            default -> { return false; }
        }
        return true;
    }

    // ===================== economy =====================
    private void balance(CommandSender s, String[] a) {
        if (a.length > 0) {
            PlayerData t = st.find(a[0]);
            if (t == null) { Util.err(s, "Unknown player."); return; }
            Util.info(s, "<white>" + t.name + "<gray>'s balance: <green>" + Util.money(t.balance));
            return;
        }
        Player p = player(s);
        if (p == null) return;
        Util.info(p, "Balance: <green>" + Util.money(st.get(p.getUniqueId()).balance));
    }

    private void pay(CommandSender s, String[] a) {
        Player p = player(s);
        if (p == null) return;
        if (a.length < 2) { Util.usage(p, "/pay <player> <amount>"); return; }
        PlayerData t = st.find(a[0]);
        if (t == null) { Util.err(p, "That player has never joined."); return; }
        if (t.id.equals(p.getUniqueId())) { Util.err(p, "You can't pay yourself."); return; }
        if (t.blockPay) { Util.err(p, "That player isn't accepting payments."); return; }
        double amt = Util.round2(Util.parseAmount(a[1]));
        if (amt < 0.01) { Util.err(p, "Enter a valid amount (500, 2.5k, 1m ...)."); return; }
        if (!st.withdraw(p.getUniqueId(), amt)) { Util.err(p, "You don't have enough money."); return; }
        st.deposit(t.id, amt);
        Util.ok(p, "You paid <white>" + t.name + " <green>" + Util.money(amt) + ".");
        Player tp = Bukkit.getPlayer(t.id);
        if (tp != null) Util.ok(tp, "<white>" + p.getName() + " <green>paid you " + Util.money(amt) + ".");
    }

    private void eco(CommandSender s, String[] a) {
        if (!op(s)) return;
        if (a.length < 3) { Util.usage(s, "/eco <give|take|set> <player> <amount>"); return; }
        PlayerData t = st.find(a[1]);
        if (t == null) { Util.err(s, "That player has never joined."); return; }
        double amt = Util.round2(Util.parseAmount(a[2]));
        if (amt < 0) { Util.err(s, "Invalid amount."); return; }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "give" -> t.balance = Util.round2(t.balance + amt);
            case "take" -> t.balance = Math.max(0, Util.round2(t.balance - amt));
            case "set" -> t.balance = amt;
            default -> { Util.usage(s, "/eco <give|take|set> <player> <amount>"); return; }
        }
        Util.ok(s, t.name + "'s balance is now " + Util.money(t.balance) + ".");
    }

    // ===================== homes =====================
    private String homeName(String[] a) {
        if (a.length == 0) return "home";
        String n = a[0].toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
        if (n.length() > 16) n = n.substring(0, 16);
        return n.isEmpty() ? "home" : n;
    }

    private void sethome(CommandSender s, String[] a) {
        Player p = player(s);
        if (p == null) return;
        PlayerData d = st.get(p.getUniqueId());
        String n = homeName(a);
        int limit = st.limit(d, "homes");
        if (!d.homes.containsKey(n) && d.homes.size() >= limit) {
            Util.err(p, "You've reached your home limit (" + limit + ").");
            return;
        }
        d.homes.put(n, Store.enc(p.getLocation()));
        Util.ok(p, "Home <white>" + n + " <green>set. (" + d.homes.size() + "/" + limit + ")");
    }

    private void home(CommandSender s, String[] a) {
        Player p = player(s);
        if (p == null) return;
        if (a.length == 0) { new Menus.Homes(pl, p).open(p); return; }
        PlayerData d = st.get(p.getUniqueId());
        String n = homeName(a);
        String enc = d.homes.get(n);
        if (enc == null) { Util.err(p, "No home named " + n + ". Use /homes to see yours."); return; }
        Location l = Store.dec(enc);
        if (l == null) { Util.err(p, "That home's world is missing."); return; }
        Teleports.start(pl, p, l, n);
    }

    private void delhome(CommandSender s, String[] a) {
        Player p = player(s);
        if (p == null) return;
        PlayerData d = st.get(p.getUniqueId());
        String n = homeName(a);
        if (d.homes.remove(n) != null) Util.ok(p, "Home <white>" + n + " <green>deleted.");
        else Util.err(p, "No home named " + n + ".");
    }

    private void homes(CommandSender s) {
        Player p = player(s);
        if (p == null) return;
        new Menus.Homes(pl, p).open(p);
    }

    // ===================== auction / orders =====================
    private void auction(CommandSender s, String[] a) {
        Player p = player(s);
        if (p == null) return;
        if (a.length == 0) { new Menus.Auction(pl, p, "", false).open(p); return; }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "sell" -> ahSell(p, a);
            case "mine" -> new Menus.Auction(pl, p, "", true).open(p);
            case "search" -> new Menus.Auction(pl, p, a.length > 1 ? a[1] : "", false).open(p);
            default -> new Menus.Auction(pl, p, a[0], false).open(p);
        }
    }

    private void ahSell(Player p, String[] a) {
        if (a.length < 2) { Util.usage(p, "/ah sell <price>   (hold the item in your hand)"); return; }
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) { Util.err(p, "Hold the item you want to sell."); return; }
        PlayerData d = st.get(p.getUniqueId());
        int limit = st.limit(d, "auction");
        int count = st.listingCount(p.getUniqueId());
        if (count >= limit) { Util.err(p, "You've used all your auction slots (" + limit + ")."); return; }
        double price = Util.round2(Util.parseAmount(a[1]));
        if (price < 0.01 || price > 1e13) { Util.err(p, "Enter a valid price (500, 2.5k, 1m ...)."); return; }
        Store.Listing l = new Store.Listing();
        l.id = st.nextListing++;
        l.seller = p.getUniqueId();
        l.sellerName = p.getName();
        l.item = hand.clone();
        l.price = price;
        l.expires = System.currentTimeMillis() + pl.getConfig().getLong("auction.duration-hours", 48) * 3_600_000L;
        st.listings.put(l.id, l);
        p.getInventory().setItemInMainHand(null);
        Util.ok(p, "Listed <white>" + Util.name(l.item) + " <green>for " + Util.money(price) + ". (" + (count + 1) + "/" + limit + " slots)");
    }

    private void order(CommandSender s, String[] a) {
        Player p = player(s);
        if (p == null) return;
        if (a.length == 0) { new Menus.Orders(pl, p, false).open(p); return; }
        if (a[0].equalsIgnoreCase("mine")) { new Menus.Orders(pl, p, true).open(p); return; }
        if (a.length < 3) { Util.usage(p, "/order <item> <amount> <price-each>   (or /orders to browse)"); return; }
        Material m = Material.matchMaterial(a[0]);
        if (m == null || m.isAir() || !m.isItem()) { Util.err(p, "Unknown item: " + a[0]); return; }
        int amount;
        try { amount = Integer.parseInt(a[1]); } catch (NumberFormatException e) { Util.err(p, "Amount must be a whole number."); return; }
        int max = pl.getConfig().getInt("orders.max-amount", 100000);
        if (amount < 1 || amount > max) { Util.err(p, "Amount must be between 1 and " + max + "."); return; }
        double price = Util.round2(Util.parseAmount(a[2]));
        if (price < 0.01) { Util.err(p, "Enter a valid price per item."); return; }
        PlayerData d = st.get(p.getUniqueId());
        int limit = st.limit(d, "orders");
        int count = st.orderCount(p.getUniqueId());
        if (count >= limit) { Util.err(p, "You've used all your order slots (" + limit + ")."); return; }
        double total = Util.round2(price * amount);
        if (!st.withdraw(p.getUniqueId(), total)) { Util.err(p, "You need " + Util.money(total) + " to place that order."); return; }
        Store.Order o = new Store.Order();
        o.id = st.nextOrder++;
        o.owner = p.getUniqueId();
        o.ownerName = p.getName();
        o.mat = m;
        o.amount = amount;
        o.price = price;
        st.orders.put(o.id, o);
        Util.ok(p, "Order placed: <white>" + amount + "x " + Util.pretty(m.name()) + " <green>at " + Util.money(price) + " each (" + Util.money(total) + " held). Delivered items arrive in /stash. (" + (count + 1) + "/" + limit + " slots)");
    }

    // ===================== friends =====================
    private void friend(CommandSender s, String[] a) {
        Player p = player(s);
        if (p == null) return;
        PlayerData d = st.get(p.getUniqueId());
        if (a.length == 0) { new Menus.Friends(pl, p, 0).open(p); return; }
        String sub = a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("list")) { friends(p); return; }
        if (a.length < 2) { Util.usage(p, "/friend " + sub + " <player>"); return; }
        PlayerData t = st.find(a[1]);
        if (t == null) { Util.err(p, "That player has never joined."); return; }
        if (t.id.equals(p.getUniqueId())) { Util.err(p, "That's you!"); return; }
        if (sub.equals("add") && t.blockFriends) { Util.err(p, "That player isn't accepting friend requests."); return; }
        switch (sub) {
            case "add" -> {
                if (d.friends.contains(t.id)) { Util.err(p, "You're already friends."); return; }
                if (d.requests.remove(t.id)) { makeFriends(d, t, p); return; }
                if (!t.requests.add(p.getUniqueId())) { Util.err(p, "You already sent them a request."); return; }
                Util.ok(p, "Friend request sent to <white>" + t.name + "<green>.");
                Player tp = Bukkit.getPlayer(t.id);
                if (tp != null) Util.info(tp, "<white>" + p.getName() + " <gray>sent you a friend request. <green>/friend accept " + p.getName());
            }
            case "accept" -> {
                if (!d.requests.remove(t.id)) { Util.err(p, "No friend request from that player."); return; }
                makeFriends(d, t, p);
            }
            case "deny" -> {
                if (d.requests.remove(t.id)) Util.info(p, "Request denied.");
                else Util.err(p, "No friend request from that player.");
            }
            case "remove" -> {
                if (d.friends.remove(t.id)) { t.friends.remove(d.id); Util.info(p, "Removed <white>" + t.name + "<gray> from your friends."); }
                else Util.err(p, "You aren't friends with that player.");
            }
            default -> Util.usage(p, "/friend <add|accept|deny|remove|list> [player]");
        }
    }

    private void makeFriends(PlayerData d, PlayerData t, Player p) {
        d.friends.add(t.id);
        t.friends.add(d.id);
        Util.ok(p, "You and <white>" + t.name + " <green>are now friends!");
        Player tp = Bukkit.getPlayer(t.id);
        if (tp != null) Util.ok(tp, "You and <white>" + p.getName() + " <green>are now friends!");
    }

    private void friends(CommandSender s) {
        Player p = player(s);
        if (p == null) return;
        PlayerData d = st.get(p.getUniqueId());
        if (d.friends.isEmpty()) Util.info(p, "You have no friends yet. Use <white>/friend add [player]");
        else {
            Util.info(p, "<yellow>Friends (" + d.friends.size() + "):");
            for (UUID id : d.friends) {
                PlayerData f = st.players.get(id);
                if (f == null) continue;
                boolean on = Bukkit.getPlayer(id) != null;
                p.sendMessage(Util.c((on ? "<green> ● <white>" : "<dark_gray> ● <gray>") + f.name));
            }
        }
        if (!d.requests.isEmpty()) {
            List<String> n = new ArrayList<>();
            for (UUID id : d.requests) { PlayerData r = st.players.get(id); if (r != null) n.add(r.name); }
            Util.info(p, "<yellow>Pending requests: <white>" + String.join(", ", n) + " <gray>(/friend accept [name])");
        }
    }

    // ===================== staff / ranks =====================
    private String reason(String[] a, int from) {
        return a.length > from ? String.join(" ", Arrays.copyOfRange(a, from, a.length)) : "Banned by staff";
    }

    private void staff(CommandSender s, String[] a) {
        Staff sf = pl.staff;
        if (!sf.isStaff(s)) { Util.err(s, "You must be staff to use this."); return; }
        if (a.length == 0) {
            Player p = player(s);
            if (p != null) new Menus.StaffMain(pl).open(p);
            return;
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("spawn")) { Player p = player(s); if (p != null) sf.spawn(p); return; }
        if (a.length < 2) { Util.usage(s, "/staff [spawn|stash|ban|unban|kick|mute|freeze|tp] <player>"); return; }
        switch (sub) {
            case "stash" -> { Player p = player(s); if (p != null) sf.stash(p, a[1]); }
            case "ban" -> sf.ban(s, a[1], reason(a, 2));
            case "unban" -> sf.unban(s, a[1]);
            case "kick" -> sf.kick(s, a[1], a.length > 2 ? String.join(" ", Arrays.copyOfRange(a, 2, a.length)) : "Kicked by staff");
            case "mute" -> sf.mute(s, a[1]);
            case "freeze" -> sf.freeze(s, a[1]);
            case "tp" -> { Player p = player(s); if (p != null) sf.tp(p, a[1]); }
            default -> Util.usage(s, "/staff [spawn|stash|ban|unban|kick|mute|freeze|tp] <player>");
        }
    }

    private void rank(CommandSender s, String[] a) {
        if (!op(s)) return;
        if (a.length < 2) { Util.usage(s, "/rank <player> <default|moderator|admin|owner>"); return; }
        PlayerData t = st.find(a[0]);
        if (t == null) { Util.err(s, "That player has never joined."); return; }
        Rank r = Rank.parse(a[1]);
        if (r == null) { Util.err(s, "Ranks: default, moderator, admin, owner."); return; }
        t.rank = r;
        Util.ok(s, "<white>" + t.name + " <green>is now <white>" + r.display + "<green>.");
        Player tp = Bukkit.getPlayer(t.id);
        if (tp != null) { pl.applyTab(tp); Util.ok(tp, "Your rank is now <white>" + r.display + "<green>."); }
    }

    // ===================== shards =====================
    private void shards(CommandSender s) {
        Player p = player(s);
        if (p == null) return;
        PlayerData d = st.get(p.getUniqueId());
        int per = pl.getConfig().getInt("shards.per-interval." + d.rank.name().toLowerCase(Locale.ROOT), pl.getConfig().getInt("shards.per-interval.default", 1));
        Util.info(p, "Shards: <aqua>" + Util.compact(d.shards) + "<gray> - you earn <aqua>" + per + "<gray> every " + pl.getConfig().getInt("shards.interval-minutes", 5) + " minutes online. Spend them in <white>/shardshop<gray>.");
    }

    private void add(CommandSender s, String[] a) {
        if (!op(s)) return;
        boolean money = a.length > 0 && a[0].equalsIgnoreCase("money");
        if (a.length < 3 || !(money || a[0].equalsIgnoreCase("shards"))) { Util.usage(s, "/add <shards|money> <player> <amount>"); return; }
        PlayerData t = st.find(a[1]);
        if (t == null) { Util.err(s, "That player has never joined."); return; }
        Player tp = Bukkit.getPlayer(t.id);
        if (money) {
            double amt = Util.round2(Util.parseAmount(a[2]));
            if (amt <= 0) { Util.err(s, "Enter a valid amount (500, 2.5k, 1m ...)."); return; }
            st.deposit(t.id, amt);
            Util.ok(s, "Gave <white>" + Util.money(amt) + " <green>to <white>" + t.name + "<green>.");
            if (tp != null) Util.ok(tp, "You received <white>" + Util.money(amt) + "<green>!");
            return;
        }
        long n;
        try { n = Long.parseLong(a[2]); } catch (NumberFormatException e) { Util.err(s, "Amount must be a whole number."); return; }
        if (n <= 0) { Util.err(s, "Amount must be positive."); return; }
        t.shards += n;
        Util.ok(s, "Gave <white>" + Util.compact(n) + " shards <green>to <white>" + t.name + "<green>.");
        if (tp != null) Util.ok(tp, "You received <aqua>" + Util.compact(n) + " shards<green>!");
    }

    // ===================== EOKD+ tiers =====================
    private String perks(int tier) {
        String b = "limits." + (tier == 0 ? "default" : "tier" + tier) + ".";
        return pl.getConfig().getInt(b + "homes") + " homes, " + pl.getConfig().getInt(b + "auction") + " auction slots, " + pl.getConfig().getInt(b + "orders") + " order slots";
    }

    private void was(CommandSender s, int tier, String[] a) {
        if (!op(s)) return;
        String tag = "EOKD" + "+".repeat(tier);
        if (a.length < 1) { Util.usage(s, "/" + tag + " <player>"); return; }
        PlayerData t = st.find(a[0]);
        if (t == null) { Util.err(s, "That player has never joined."); return; }
        t.tier = tier;
        Util.ok(s, "Gave <white>" + t.name + " <green>" + tag + ": " + perks(tier) + ".");
        Player tp = Bukkit.getPlayer(t.id);
        if (tp != null) Util.ok(tp, "You now have <gold>" + tag + "<green>: " + perks(tier) + "!");
    }

    private void wasAdmin(CommandSender s, String[] a) {
        if (!op(s)) return;
        if (a.length < 2) { Util.usage(s, "/eokd <reset|info> <player>"); return; }
        PlayerData t = st.find(a[1]);
        if (t == null) { Util.err(s, "That player has never joined."); return; }
        if (a[0].equalsIgnoreCase("reset")) {
            t.tier = 0;
            Util.ok(s, "Reset <white>" + t.name + " <green>to the default limits (" + perks(0) + ").");
        } else {
            Util.info(s, "<white>" + t.name + "<gray>: " + (t.tier == 0 ? "no EOKD+" : "EOKD" + "+".repeat(t.tier)) + " - " + perks(t.tier));
        }
    }

    // ===================== spawners / misc =====================
    private void spawner(CommandSender s, String[] a) {
        if (!op(s)) return;
        if (a.length < 3 || !a[0].equalsIgnoreCase("give")) { Util.usage(s, "/spawner give <player> <mob> [amount]"); return; }
        Player t = Bukkit.getPlayerExact(a[1]);
        if (t == null) { Util.err(s, "That player isn't online."); return; }
        String type = a[2].toUpperCase(Locale.ROOT);
        if (!pl.spawners.isValid(type)) { Util.err(s, "Unknown/unsupported mob. Configured: " + String.join(", ", pl.spawners.types())); return; }
        int amt = 1;
        if (a.length > 3) {
            try { amt = Math.max(1, Math.min(64, Integer.parseInt(a[3]))); } catch (NumberFormatException e) { Util.err(s, "Amount must be a number."); return; }
        }
        st.give(t, pl.spawners.createItem(type, amt));
        Util.ok(s, "Gave " + amt + "x " + Util.pretty(type) + " spawner to " + t.getName() + ".");
    }

    private void setspawn(CommandSender s) {
        if (!op(s)) return;
        Player p = player(s);
        if (p == null) return;
        st.spawn = Store.enc(p.getLocation());
        p.getWorld().setSpawnLocation(p.getLocation());
        Util.ok(p, "Spawn set.");
    }

    private void reload(CommandSender s) {
        if (!op(s)) return;
        pl.reloadConfig();
        st.reloadPrices();
        pl.spawners.reloadLoot();
        Util.ok(s, "SMPCore config reloaded.");
    }

    // ===================== tpa / mannequin =====================
    private record TpaReq(UUID from, boolean here, long expires) {}

    private final Map<UUID, TpaReq> tpaRequests = new HashMap<>();

    private void tpa(CommandSender s, String[] a, boolean here) {
        Player p = player(s);
        if (p == null) return;
        if (a.length < 1) { Util.usage(p, here ? "/tpahere <player>" : "/tpa <player>"); return; }
        Player t = Bukkit.getPlayerExact(a[0]);
        if (t == null) { Util.err(p, "That player isn't online."); return; }
        if (t.equals(p)) { Util.err(p, "You can't teleport to yourself."); return; }
        if (st.get(t.getUniqueId()).blockTpa) { Util.err(p, "That player isn't accepting teleport requests."); return; }
        PlayerData td = st.get(t.getUniqueId());
        if (td.flag(PlayerData.AUTO_TP) && td.friends.contains(p.getUniqueId()) && st.get(p.getUniqueId()).friends.contains(t.getUniqueId())) {
            // Friend Auto-TP: only real (mutual) friends skip the accept step
            Util.ok(t, "Auto-accepted a teleport request from your friend <white>" + p.getName() + "<green>.");
            Util.ok(p, "<white>" + t.getName() + " <green>auto-accepted your teleport request.");
            execTeleport(p, t, here);
            return;
        }
        tpaRequests.put(t.getUniqueId(), new TpaReq(p.getUniqueId(), here, System.currentTimeMillis() + 120_000L));
        Util.ok(p, "Teleport request sent to <white>" + t.getName() + "<green>. It expires in 2 minutes.");
        t.sendMessage(Util.c("<white>" + p.getName() + " <yellow>" + (here ? "wants you to teleport to them." : "wants to teleport to you.")
                + " <green>/tpaccept <gray>or <red>/tpdeny"));
    }

    private TpaReq takeRequest(Player t) {
        TpaReq r = tpaRequests.remove(t.getUniqueId());
        if (r == null || r.expires() < System.currentTimeMillis()) { Util.err(t, "You have no pending teleport request."); return null; }
        return r;
    }

    private void tpaccept(CommandSender s) {
        Player t = player(s);
        if (t == null) return;
        TpaReq r = takeRequest(t);
        if (r == null) return;
        Player from = Bukkit.getPlayer(r.from());
        if (from == null) { Util.err(t, "That player went offline."); return; }
        Util.ok(t, "Request accepted.");
        Util.ok(from, "<white>" + t.getName() + " <green>accepted your request.");
        execTeleport(from, t, r.here());
    }

    private void tpdeny(CommandSender s) {
        Player t = player(s);
        if (t == null) return;
        TpaReq r = takeRequest(t);
        if (r == null) return;
        Util.info(t, "Request denied.");
        Player from = Bukkit.getPlayer(r.from());
        if (from != null) Util.info(from, t.getName() + " denied your teleport request.");
    }

    private void mannequin(CommandSender s, String[] a) {
        if (!op(s)) return;
        Player p = player(s);
        if (p == null) return;
        if (a.length == 0) { new Menus.MannequinMenu(pl).open(p); return; }
        String act = a[0].toLowerCase(Locale.ROOT);
        if (!Mannequins.ACTIONS.contains(act)) { Util.err(p, "Options: " + String.join(", ", Mannequins.ACTIONS)); return; }
        st.give(p, pl.mannequins.createItem(act));
        Util.ok(p, "Got a <white>" + Mannequins.label(act) + "<green> mannequin. Right-click a block to place it.");
    }

    private void worth(CommandSender s) {
        Player p = player(s);
        if (p == null) return;
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) { Util.err(p, "Hold an item first."); return; }
        double unit = st.unitPrice(hand);
        if (unit <= 0) { Util.err(p, "That item can't be sold."); return; }
        Util.info(p, "<white>" + Util.pretty(hand.getType().name()) + "<gray>: <green>" + Util.money(unit) + " each <gray>(" + Util.money(unit * hand.getAmount()) + " for your stack)");
    }

    // ===================== kit / sell / extras =====================
    private void execTeleport(Player sender, Player target, boolean here) {
        Player mover = here ? target : sender;
        Player dest = here ? sender : target;
        pl.zone.allowLeave(mover); // teleporting to someone is allowed to leave spawn
        Teleports.start(pl, mover, dest.getLocation(), dest.getName());
    }

    private boolean equip(Player p, ItemStack it) {
        String n = it.getType().name();
        PlayerInventory inv = p.getInventory();
        if (n.endsWith("_HELMET") && inv.getHelmet() == null) { inv.setHelmet(it); return true; }
        if (n.endsWith("_CHESTPLATE") && inv.getChestplate() == null) { inv.setChestplate(it); return true; }
        if (n.endsWith("_LEGGINGS") && inv.getLeggings() == null) { inv.setLeggings(it); return true; }
        if (n.endsWith("_BOOTS") && inv.getBoots() == null) { inv.setBoots(it); return true; }
        return false;
    }

    private void kit(CommandSender s, String[] a) {
        if (a.length >= 1 && a[0].equalsIgnoreCase("reset")) {
            if (!op(s)) return;
            if (a.length < 2) { Util.usage(s, "/kit reset <player>"); return; }
            PlayerData t = st.find(a[1]);
            if (t == null) { Util.err(s, "That player has never joined."); return; }
            t.kitUses = 0;
            Util.ok(s, "Reset " + t.name + "'s kit uses.");
            return;
        }
        Player p = player(s);
        if (p == null) return;
        PlayerData d = st.get(p.getUniqueId());
        int limit = st.limit(d, "kit");
        if (d.kitUses >= limit) { Util.err(p, "You've used all " + limit + " of your kits. Get EOKD+ for more."); return; }
        for (String line : pl.getConfig().getStringList("kit.items")) {
            String[] parts = line.trim().split("\\s+");
            Material m = Material.matchMaterial(parts[0]);
            if (m == null) { pl.getLogger().warning("Unknown kit item in config: " + parts[0]); continue; }
            int amt = 1;
            if (parts.length > 1) {
                try { amt = Math.max(1, Integer.parseInt(parts[1])); } catch (NumberFormatException ignored) { }
            }
            ItemStack it = new ItemStack(m, amt);
            if (!equip(p, it)) st.give(p, it);
        }
        d.kitUses++;
        Util.ok(p, "Kit claimed! <gray>(" + d.kitUses + "/" + limit + " uses)");
    }

    private void sell(CommandSender s, String[] a) {
        Player p = player(s);
        if (p == null) return;
        if (a.length == 0) { new Menus.Sell(pl).open(p); return; }
        boolean all = a[0].equalsIgnoreCase("all");
        if (!all && !a[0].equalsIgnoreCase("hand")) { Util.usage(p, "/sell [hand|all]   (no argument opens the sell menu)"); return; }
        PlayerInventory inv = p.getInventory();
        double total = 0;
        int sold = 0;
        if (!all) {
            ItemStack h = inv.getItemInMainHand();
            double u = st.unitPrice(h);
            if (u <= 0) { Util.err(p, h.getType().isAir() ? "Hold the item you want to sell." : "That item can't be sold."); return; }
            total = u * h.getAmount();
            sold = h.getAmount();
            inv.setItemInMainHand(null);
        } else {
            ItemStack[] c = inv.getStorageContents();
            for (int i = 0; i < c.length; i++) {
                ItemStack it = c[i];
                if (it == null || it.hasItemMeta()) continue; // /sell all skips enchanted or renamed items
                double u = st.unitPrice(it);
                if (u <= 0) continue;
                total += u * it.getAmount();
                sold += it.getAmount();
                c[i] = null;
            }
            inv.setStorageContents(c);
        }
        if (sold == 0) { Util.info(p, "Nothing to sell. (/sell all skips enchanted or renamed items - use /sell hand or /sell for those.)"); return; }
        total = Util.round2(total);
        st.deposit(p.getUniqueId(), total);
        Util.ok(p, "Sold <white>" + sold + " items <green>for " + Util.money(total) + ".");
    }

    private void spawnstash(CommandSender s) {
        Player p = player(s);
        if (p == null) return;
        if (!p.hasPermission("smpcore.spawnstash")) { Util.err(p, "You don't have permission to place a stash."); return; }
        SpawnStash.place(pl, p);
    }

    private void parkour(CommandSender s, String[] a) {
        Player p = player(s);
        if (p == null) return;
        if (a.length > 0 && a[0].equalsIgnoreCase("quit")) {
            Util.info(p, pl.special.quit(p) ? "Parkour run cancelled." : "You're not in a parkour run.");
            return;
        }
        Util.info(p, "Your best parkour time: <white>" + pl.special.bestTime(st.get(p.getUniqueId())) + "<gray>. /checkpoint returns you to your last checkpoint.");
    }

    private void specialblock(CommandSender s, String[] a) {
        if (!op(s)) return;
        Player p = player(s);
        if (p == null) return;
        String type = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "";
        if (a.length < 2 || !a[0].equalsIgnoreCase("give") || !SpecialBlocks.TYPES.contains(type)) {
            Util.usage(p, "/specialblock give <" + String.join("|", SpecialBlocks.TYPES) + ">");
            return;
        }
        st.give(p, pl.special.createItem(type));
        Util.ok(p, "Got a <white>" + type + "<green> block. Place it where you want it.");
    }

    private void baltop(CommandSender s) {
        List<PlayerData> all = new ArrayList<>(st.players.values());
        all.removeIf(d -> d.name == null);
        all.sort((x, y) -> Double.compare(y.balance, x.balance));
        Util.info(s, "<yellow>Richest players:");
        for (int i = 0; i < Math.min(10, all.size()); i++) {
            s.sendMessage(Util.c("<gray>" + (i + 1) + ". <white>" + all.get(i).name + " <green>" + Util.money(all.get(i).balance)));
        }
    }

    private void back(CommandSender s) {
        Player p = player(s);
        if (p == null) return;
        Location l = st.back.get(p.getUniqueId());
        if (l == null) { Util.err(p, "You have nowhere to go back to."); return; }
        st.back.put(p.getUniqueId(), p.getLocation());
        p.teleportAsync(l);
        Util.ok(p, "Teleported back.");
    }

    private String cleanName(String s) {
        String n = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
        return n.length() > 24 ? n.substring(0, 24) : n;
    }

    private void warps(CommandSender s) {
        Util.info(s, "Warps: <white>" + (st.warps.isEmpty() ? "none" : String.join("<gray>, <white>", st.warps.keySet())));
    }

    private void warp(CommandSender s, String[] a) {
        Player p = player(s);
        if (p == null) return;
        if (a.length == 0) { warps(p); return; }
        String n = cleanName(a[0]);
        String enc = st.warps.get(n);
        if (enc == null) { Util.err(p, "No warp named " + n + "."); warps(p); return; }
        Location l = Store.dec(enc);
        if (l == null) { Util.err(p, "That warp's world is missing."); return; }
        p.teleportAsync(l);
        Util.ok(p, "Warped to <white>" + n + "<green>.");
    }

    private void setwarp(CommandSender s, String[] a) {
        if (!op(s)) return;
        Player p = player(s);
        if (p == null) return;
        if (a.length < 1 || cleanName(a[0]).isEmpty()) { Util.usage(p, "/setwarp <name>"); return; }
        st.warps.put(cleanName(a[0]), Store.enc(p.getLocation()));
        Util.ok(p, "Warp <white>" + cleanName(a[0]) + "<green> set.");
    }

    private void delwarp(CommandSender s, String[] a) {
        if (!op(s)) return;
        if (a.length < 1) { Util.usage(s, "/delwarp <name>"); return; }
        if (st.warps.remove(cleanName(a[0])) != null) Util.ok(s, "Warp deleted.");
        else Util.err(s, "No such warp.");
    }

    // ===================== tab completion =====================
    private List<String> online() {
        List<String> l = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) l.add(p.getName());
        return l;
    }

    private List<String> filter(List<String> in, String prefix) {
        List<String> out = new ArrayList<>();
        for (String s : in) if (s.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) out.add(s);
        return out;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        String last = a[a.length - 1];
        switch (cmd.getName().toLowerCase(Locale.ROOT)) {
            case "pay", "balance", "eokd+", "eokd++", "eokd+++" -> { if (a.length == 1) return filter(online(), last); }
            case "friend" -> {
                if (a.length == 1) return filter(List.of("add", "accept", "deny", "remove", "list"), last);
                if (a.length == 2) return filter(online(), last);
            }
            case "staff" -> {
                if (a.length == 1) return filter(List.of("spawn", "stash", "ban", "unban", "kick", "mute", "freeze", "tp"), last);
                if (a.length == 2) return filter(online(), last);
            }
            case "add" -> {
                if (a.length == 1) return filter(List.of("shards", "money"), last);
                if (a.length == 2) return filter(online(), last);
            }
            case "rank" -> {
                if (a.length == 1) return filter(online(), last);
                if (a.length == 2) return filter(List.of("default", "moderator", "admin", "owner"), last);
            }
            case "eokd" -> {
                if (a.length == 1) return filter(List.of("reset", "info"), last);
                if (a.length == 2) return filter(online(), last);
            }
            case "spawner" -> {
                if (a.length == 1) return filter(List.of("give"), last);
                if (a.length == 2) return filter(online(), last);
                if (a.length == 3) return filter(new ArrayList<>(pl.spawners.types()), last);
            }
            case "eco" -> {
                if (a.length == 1) return filter(List.of("give", "take", "set"), last);
                if (a.length == 2) return filter(online(), last);
            }
            case "auction" -> { if (a.length == 1) return filter(List.of("sell", "mine", "search"), last); }
            case "order" -> { if (a.length == 1) return filter(List.of("mine"), last); }
            case "home", "delhome" -> {
                if (a.length == 1 && s instanceof Player p) return filter(new ArrayList<>(st.get(p.getUniqueId()).homes.keySet()), last);
            }
            case "sell" -> { if (a.length == 1) return filter(List.of("hand", "all"), last); }
            case "specialblock" -> {
                if (a.length == 1) return filter(List.of("give"), last);
                if (a.length == 2) return filter(SpecialBlocks.TYPES, last);
            }
            case "kit" -> { if (a.length == 1 && s.isOp()) return filter(List.of("reset"), last); }
            case "warp", "delwarp" -> { if (a.length == 1) return filter(new ArrayList<>(st.warps.keySet()), last); }
            case "tpa", "tpahere" -> { if (a.length == 1) return filter(online(), last); }
            case "mannequin" -> { if (a.length == 1) return filter(Mannequins.ACTIONS, last); }
            default -> { }
        }
        return List.of();
    }
}
