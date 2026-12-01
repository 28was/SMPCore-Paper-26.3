package dev.smpcore;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Per-player scoreboard: the sidebar (stats + layout chosen in /settings) and the money shown
 * under every player's name tag. Each viewer has their own scoreboard, so both are per-viewer settings.
 */
public class Sidebar {
    private final SMPCore pl;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private final Map<UUID, String[]> last = new HashMap<>();

    public Sidebar(SMPCore pl) { this.pl = pl; }

    private static String entry(int i) { return "\u00a7" + Integer.toHexString(i); }

    private List<String> lines(PlayerData d) {
        List<String> src = pl.getConfig().getStringList("scoreboard.lines");
        List<String> out = new ArrayList<>();
        for (int i = 0; i < src.size(); i++) {
            String line = src.get(i);
            boolean footer = i == src.size() - 1;
            if (line.contains("%money%") && d.flag(PlayerData.HIDE_STAT_MONEY)) continue;
            if (line.contains("%shards%") && d.flag(PlayerData.HIDE_STAT_SHARDS)) continue;
            if (line.contains("%kills%") && d.flag(PlayerData.HIDE_STAT_KILLS)) continue;
            if (line.contains("%deaths%") && d.flag(PlayerData.HIDE_STAT_DEATHS)) continue;
            if (line.contains("%playtime%") && d.flag(PlayerData.HIDE_STAT_PLAYTIME)) continue;
            if (d.layout == 1 && !line.contains("%") && !footer) continue;                       // compact: no decoration
            if (d.layout == 2 && !footer && !line.contains("%money%") && !line.contains("%shards%")) continue; // minimal
            out.add(line);
        }
        return out;
    }

    public void update(Player p) {
        UUID id = p.getUniqueId();
        PlayerData d = pl.store.get(id);
        boolean board = !d.hideBoard && pl.getConfig().getBoolean("scoreboard.enabled", true);
        boolean money = !d.flag(PlayerData.HIDE_MONEY) && pl.getConfig().getBoolean("show-player-money", true);
        if (!board && !money) {
            if (boards.remove(id) != null) {
                last.remove(id);
                p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
            }
            return;
        }
        Scoreboard sb = boards.get(id);
        if (sb == null) {
            sb = Bukkit.getScoreboardManager().getNewScoreboard();
            boards.put(id, sb);
            last.put(id, new String[16]);
            p.setScoreboard(sb);
        }
        String[] cache = last.get(id);

        // ---- sidebar ----
        Objective side = sb.getObjective("smp");
        if (board) {
            if (side == null) {
                side = sb.registerNewObjective("smp", Criteria.DUMMY, Util.c(pl.getConfig().getString("scoreboard.title", "<yellow>EOKD")));
                side.setDisplaySlot(DisplaySlot.SIDEBAR);
                side.numberFormat(NumberFormat.blank());
            }
            List<String> ls = lines(d);
            int n = Math.min(ls.size(), 15);
            for (int i = 0; i < n; i++) {
                String en = entry(i);
                Team t = sb.getTeam("l" + i);
                if (t == null) {
                    t = sb.registerNewTeam("l" + i);
                    t.addEntry(en);
                }
                String text = ls.get(i)
                        .replace("%money%", Util.money(d.balance))
                        .replace("%shards%", Util.compact(d.shards))
                        .replace("%kills%", String.valueOf(d.kills))
                        .replace("%deaths%", String.valueOf(d.deaths))
                        .replace("%playtime%", (d.playMinutes / 60) + "h " + (d.playMinutes % 60) + "m")
                        .replace("%rank%", d.rank.display);
                if (!text.equals(cache[i])) {
                    t.prefix(Util.c(text));
                    cache[i] = text;
                }
                side.getScore(en).setScore(n - i);
            }
            for (int i = n; i < 15; i++) {
                if (cache[i] != null) {
                    sb.resetScores(entry(i));
                    cache[i] = null;
                }
            }
        } else if (side != null) {
            side.unregister();
            for (int i = 0; i < 16; i++) {
                Team t = sb.getTeam("l" + i);
                if (t != null) t.unregister();
                cache[i] = null;
            }
        }

        // ---- money under name tags (every online player's balance, shown only to this viewer) ----
        Objective below = sb.getObjective("money");
        if (money) {
            if (below == null) {
                below = sb.registerNewObjective("money", Criteria.DUMMY, Util.c("<green>$"));
                below.setDisplaySlot(DisplaySlot.BELOW_NAME);
            }
            for (Player t : Bukkit.getOnlinePlayers()) {
                long bal = Math.round(pl.store.get(t.getUniqueId()).balance);
                below.getScore(t.getName()).setScore((int) Math.min(Integer.MAX_VALUE, Math.max(0, bal)));
            }
        } else if (below != null) {
            below.unregister();
        }
    }

    public void remove(Player p) {
        boards.remove(p.getUniqueId());
        last.remove(p.getUniqueId());
    }
}
