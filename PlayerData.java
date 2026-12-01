package dev.smpcore;

import org.bukkit.inventory.ItemStack;

import java.util.*;

public class PlayerData {
    public final UUID id;
    public String name;
    public double balance;
    public long shards;
    public int tier;                       // 0 = none, 1 = EOKD+, 2 = EOKD++, 3 = EOKD+++
    public Rank rank = Rank.DEFAULT;
    public final Map<String, String> homes = new LinkedHashMap<>();
    public final Set<UUID> friends = new LinkedHashSet<>();
    public final Set<UUID> requests = new LinkedHashSet<>();
    public final List<ItemStack> stash = new ArrayList<>();
    public int shardMinutes, kills, deaths;
    public long playMinutes;
    public boolean muted;
    public boolean hideBoard, blockTpa, blockPay, blockFriends;   // /settings toggles
    public final ItemStack[] ender = new ItemStack[54];
    public int kitUses;
    public long parkourBest;
    // /settings bit flags (0 = default). "HIDE"/"NO" flags: setting is ON when the bit is NOT set.
    public int settings;
    public int layout;   // 0 full, 1 compact, 2 minimal
    public static final int HIDE_MONEY = 1, HIDE_CHAT = 2, AUTO_TP = 4, NO_FRIEND_NOTIFY = 8, DOUBLE_JUMP = 16, MOB_SPOT = 32,
            NO_CLICK = 64, NO_ACTIONBAR = 128, HIDE_STAT_MONEY = 256, HIDE_STAT_SHARDS = 512, HIDE_STAT_KILLS = 1024,
            HIDE_STAT_DEATHS = 2048, HIDE_STAT_PLAYTIME = 4096;
    public boolean flag(int f) { return (settings & f) != 0; }
    public void flip(int f) { settings ^= f; }            // double ender chest

    public PlayerData(UUID id) { this.id = id; }
}
