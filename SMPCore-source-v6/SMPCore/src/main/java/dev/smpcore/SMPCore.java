package dev.smpcore;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

public class SMPCore extends JavaPlugin {
    public Store store;
    public SpawnerManager spawners;
    public Staff staff;
    public Sidebar sidebar;
    public ShardTools tools;
    public Mannequins mannequins;
    public SpawnZone zone;
    public SpecialBlocks special;
    public Extras extras;

    private static final String[] COMMANDS = {
            "balance", "pay", "sethome", "home", "delhome", "homes", "shop", "sell", "auction", "order", "stash",
            "friend", "friends", "staff", "rank", "shards", "shardshop", "add", "eokd+", "eokd++", "eokd+++", "eokd",
            "spawner", "spawn", "setspawn", "eco", "smpcore", "tpa", "tpahere", "tpaccept", "tpdeny", "rtp", "rtpq",
            "settings", "mannequin", "enderchest", "worth", "kit", "spawnstash", "checkpoint", "parkour", "specialblock",
            "baltop", "back", "warp", "warps", "setwarp", "delwarp"
    };

    @Override
    public void onEnable() {
        saveDefaultConfig();
        migrateConfig();
        store = new Store(this);
        store.load();
        store.reloadPrices();
        spawners = new SpawnerManager(this);
        spawners.reloadLoot();
        tools = new ShardTools(this);
        mannequins = new Mannequins(this);
        zone = new SpawnZone(this);
        special = new SpecialBlocks(this);
        extras = new Extras(this);
        staff = new Staff(this);
        sidebar = new Sidebar(this);

        Commands cmds = new Commands(this);
        for (String n : COMMANDS) {
            PluginCommand pc = getCommand(n);
            if (pc == null) { getLogger().warning("Command not registered: " + n); continue; }
            pc.setExecutor(cmds);
            pc.setTabCompleter(cmds);
        }

        getServer().getPluginManager().registerEvents(new Listeners(this), this);
        getServer().getPluginManager().registerEvents(spawners, this);
        getServer().getPluginManager().registerEvents(tools, this);
        getServer().getPluginManager().registerEvents(mannequins, this);
        getServer().getPluginManager().registerEvents(zone, this);
        getServer().getPluginManager().registerEvents(special, this);
        getServer().getPluginManager().registerEvents(extras, this);

        BukkitScheduler sch = getServer().getScheduler();
        sch.runTaskTimer(this, this::everyMinute, 1200L, 1200L);
        sch.runTaskTimer(this, this::updateSidebars, 40L, 20L);
        long iv = Math.max(5, getConfig().getLong("spawners.interval-seconds", 20)) * 20L;
        sch.runTaskTimer(this, spawners::tick, iv, iv);
        sch.runTaskTimer(this, store::save, 3600L, 3600L);
        sch.runTaskTimer(this, special::tick, 20L, 10L);
        sch.runTaskTimer(this, extras::spotTick, 40L, 20L);
        getLogger().info("SMPCore enabled.");
    }

    @Override
    public void onDisable() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu m) m.shutdown(p);
        }
        if (store != null) store.save();
    }

    private static final int CONFIG_VERSION = 3;

    /** Old config.yml -> saved as config-backup-vN.yml and replaced by the new default. data.yml (money, shards, homes...) is never touched. */
    private void migrateConfig() {
        File f = new File(getDataFolder(), "config.yml");
        int ver = YamlConfiguration.loadConfiguration(f).getInt("config-version", 0);
        if (ver >= CONFIG_VERSION) return;
        try {
            Files.copy(f.toPath(), new File(getDataFolder(), "config-backup-v" + ver + ".yml").toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            getLogger().warning("Could not back up config.yml: " + ex.getMessage());
        }
        saveResource("config.yml", true);
        reloadConfig();
        getLogger().warning("config.yml was updated to version " + CONFIG_VERSION + " (old copy: config-backup-v" + ver + ".yml). Player data was not changed.");
    }

    public void applyTab(Player p) {
        PlayerData d = store.get(p.getUniqueId());
        p.playerListName(Util.c(d.rank.prefix + "<white>" + p.getName()));
    }

    private void updateSidebars() {
        if (!getConfig().getBoolean("scoreboard.enabled", true)) return;
        for (Player p : Bukkit.getOnlinePlayers()) sidebar.update(p);
    }

    private void everyMinute() {
        int interval = Math.max(1, getConfig().getInt("shards.interval-minutes", 5));
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerData d = store.get(p.getUniqueId());
            d.playMinutes++;
            d.shardMinutes++;
            tools.sweep(p);
            if (d.shardMinutes >= interval) {
                d.shardMinutes = 0;
                int amt = getConfig().getInt("shards.per-interval." + d.rank.name().toLowerCase(Locale.ROOT),
                        getConfig().getInt("shards.per-interval.default", 1));
                d.shards += amt;
                Util.info(p, "<aqua>+" + amt + " shard" + (amt == 1 ? "" : "s") + " <gray>for playing.");
            }
        }
        store.expire();
    }
}
