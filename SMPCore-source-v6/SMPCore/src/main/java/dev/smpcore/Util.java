package dev.smpcore;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.command.CommandSender;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

public final class Util {
    private static final MiniMessage MM = MiniMessage.miniMessage();

    private Util() {}

    public static Component c(String s) {
        return MM.deserialize(s).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static void ok(CommandSender s, String m) { s.sendMessage(c("<green>" + m)); }
    public static void err(CommandSender s, String m) { s.sendMessage(c("<red>" + m)); }
    public static void info(CommandSender s, String m) { s.sendMessage(c("<gray>" + m)); }
    public static void usage(CommandSender s, String u) { s.sendMessage(Component.text("Usage: " + u, NamedTextColor.RED)); }

    public static String money(double v) {
        double a = Math.abs(v);
        double n = a;
        String sfx = "";
        if (a >= 1e12) { n = a / 1e12; sfx = "T"; }
        else if (a >= 1e9) { n = a / 1e9; sfx = "B"; }
        else if (a >= 1e6) { n = a / 1e6; sfx = "M"; }
        else if (a >= 1e3) { n = a / 1e3; sfx = "K"; }
        return (v < 0 ? "-" : "") + "$" + trim(n) + sfx;
    }

    private static String trim(double d) {
        String t = String.format(Locale.US, "%.2f", d);
        if (t.contains(".")) {
            t = t.replaceAll("0+$", "");
            if (t.endsWith(".")) t = t.substring(0, t.length() - 1);
        }
        return t;
    }

    /** 1K / 2.5M / 3B / 1T style short numbers (no currency sign). */
    public static String compact(double v) {
        double a = Math.abs(v);
        double n = a;
        String sfx = "";
        if (a >= 1e12) { n = a / 1e12; sfx = "T"; }
        else if (a >= 1e9) { n = a / 1e9; sfx = "B"; }
        else if (a >= 1e6) { n = a / 1e6; sfx = "M"; }
        else if (a >= 1e3) { n = a / 1e3; sfx = "K"; }
        return (v < 0 ? "-" : "") + trim(n) + sfx;
    }

    /** Applies lines like "sharpness 5" / "mending 1" to an item (vanilla enchant ids). */
    public static void applyEnchants(ItemStack it, List<String> lines) {
        for (String line : lines) {
            String[] p = line.trim().split("[\\s:]+");
            Enchantment e = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(p[0].toLowerCase(Locale.ROOT)));
            if (e == null) continue;
            int lvl = 1;
            if (p.length > 1) {
                try { lvl = Integer.parseInt(p[1]); } catch (NumberFormatException ignored) { }
            }
            it.addUnsafeEnchantment(e, lvl);
        }
    }

    /** Parses 500, 2.5k, 1m, 3b, 1t. Returns -1 when invalid. */
    public static double parseAmount(String s) {
        s = s.toLowerCase(Locale.ROOT).replace(",", "").replace("$", "");
        double mult = 1;
        if (!s.isEmpty()) {
            char l = s.charAt(s.length() - 1);
            if (l == 'k') mult = 1e3;
            else if (l == 'm') mult = 1e6;
            else if (l == 'b') mult = 1e9;
            else if (l == 't') mult = 1e12;
            if (mult != 1) s = s.substring(0, s.length() - 1);
        }
        try {
            double v = Double.parseDouble(s) * mult;
            return (Double.isNaN(v) || Double.isInfinite(v)) ? -1 : v;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static double round2(double v) { return Math.round(v * 100.0) / 100.0; }

    public static String pretty(String raw) {
        StringBuilder sb = new StringBuilder();
        for (String w : raw.toLowerCase(Locale.ROOT).split("_")) {
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    public static String name(ItemStack i) { return i.getAmount() + "x " + pretty(i.getType().name()); }

    public static String duration(long ms) {
        long m = Math.max(0, ms / 60000);
        long h = m / 60;
        long d = h / 24;
        if (d > 0) return d + "d " + (h % 24) + "h";
        if (h > 0) return h + "h " + (m % 60) + "m";
        return m + "m";
    }

    public static Material mat(String s, Material def) {
        Material m = s == null ? null : Material.matchMaterial(s);
        return m == null ? def : m;
    }

    public static ItemStack item(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        it.editMeta(meta -> {
            meta.displayName(c(name));
            if (lore.length > 0) {
                List<Component> l = new ArrayList<>();
                for (String x : lore) l.add(c(x));
                meta.lore(l);
            }
        });
        return it;
    }

    public static String itemToB64(ItemStack i) { return Base64.getEncoder().encodeToString(i.serializeAsBytes()); }
    public static ItemStack itemFromB64(String s) { return ItemStack.deserializeBytes(Base64.getDecoder().decode(s)); }
}
