package dev.smpcore;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/** Staff actions shared by the /staff GUI and the /staff subcommands. */
public class Staff {
    private static final Pattern NAME = Pattern.compile("^[A-Za-z0-9_.]{1,16}$");
    private final SMPCore pl;
    private final Store st;
    public final Set<UUID> frozen = ConcurrentHashMap.newKeySet();

    public Staff(SMPCore pl) {
        this.pl = pl;
        this.st = pl.store;
    }

    public boolean isStaff(CommandSender s) {
        if (s instanceof Player p) return p.isOp() || st.get(p.getUniqueId()).rank.isStaff();
        return true; // console
    }

    private boolean canTakeStash(CommandSender s) {
        if (s instanceof Player p) return p.isOp() || st.get(p.getUniqueId()).rank.level() >= Rank.ADMIN.level();
        return true;
    }

    /** Staff may only act on people ranked below them (ops/console can act on anyone). */
    private boolean canAct(CommandSender s, PlayerData target) {
        if (!(s instanceof Player p) || p.isOp()) return true;
        if (target == null) return true;
        if (st.get(p.getUniqueId()).rank.level() > target.rank.level()) return true;
        Util.err(s, "You can't do that to someone of equal or higher rank.");
        return false;
    }

    public void spawn(Player p) {
        if (!isStaff(p)) return;
        p.teleportAsync(st.spawnLocation());
        Util.ok(p, "Teleported to spawn.");
    }

    public void stash(Player p, String name) {
        if (!isStaff(p)) return;
        PlayerData t = st.find(name);
        if (t == null) { Util.err(p, "That player has never joined."); return; }
        new Menus.Stash(pl, t, !canTakeStash(p)).open(p);
    }

    public void ban(CommandSender s, String name, String reason) {
        if (!isStaff(s)) return;
        if (!NAME.matcher(name).matches()) { Util.err(s, "Invalid player name."); return; }
        if (!canAct(s, st.find(name))) return;
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "ban " + name + " " + reason.replace("\n", " "));
        Util.ok(s, "Banned <white>" + name + "<green> - " + reason);
    }

    public void unban(CommandSender s, String name) {
        if (!isStaff(s)) return;
        if (!NAME.matcher(name).matches()) { Util.err(s, "Invalid player name."); return; }
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "pardon " + name);
        Util.ok(s, "Unbanned <white>" + name + "<green>.");
    }

    public void kick(CommandSender s, String name, String reason) {
        if (!isStaff(s)) return;
        Player t = Bukkit.getPlayerExact(name);
        if (t == null) { Util.err(s, "That player isn't online."); return; }
        if (!canAct(s, st.get(t.getUniqueId()))) return;
        t.kick(Util.c("<red>You were kicked.<newline><gray>Reason: <white>" + reason));
        Util.ok(s, "Kicked <white>" + name + "<green>.");
    }

    public void mute(CommandSender s, String name) {
        if (!isStaff(s)) return;
        PlayerData t = st.find(name);
        if (t == null) { Util.err(s, "That player has never joined."); return; }
        if (!canAct(s, t)) return;
        t.muted = !t.muted;
        Util.ok(s, "<white>" + t.name + " <green>is now " + (t.muted ? "muted" : "unmuted") + ".");
    }

    public void freeze(CommandSender s, String name) {
        if (!isStaff(s)) return;
        Player t = Bukkit.getPlayerExact(name);
        if (t == null) { Util.err(s, "That player isn't online."); return; }
        if (!canAct(s, st.get(t.getUniqueId()))) return;
        if (frozen.remove(t.getUniqueId())) {
            Util.ok(s, "<white>" + t.getName() + " <green>unfrozen.");
            Util.info(t, "You were unfrozen.");
        } else {
            frozen.add(t.getUniqueId());
            Util.ok(s, "<white>" + t.getName() + " <green>frozen.");
            Util.err(t, "You have been frozen by staff. Do not log out.");
        }
    }

    public void tp(Player p, String name) {
        if (!isStaff(p)) return;
        Player t = Bukkit.getPlayerExact(name);
        if (t == null) { Util.err(p, "That player isn't online."); return; }
        p.teleportAsync(t.getLocation());
        Util.ok(p, "Teleported to <white>" + t.getName() + "<green>.");
    }
}
