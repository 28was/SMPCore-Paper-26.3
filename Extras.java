package dev.smpcore;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Particle;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;

/** Per-player gameplay settings: double jump and mob spotting (particles only the player themself can see). */
public class Extras implements Listener {
    private final SMPCore pl;
    private final Store st;

    public Extras(SMPCore pl) {
        this.pl = pl;
        this.st = pl.store;
    }

    private static boolean survival(Player p) {
        return p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE;
    }

    /** Called when a setting changes so a turned-off double jump never leaves the player with flight. */
    public void refresh(Player p) {
        if (!st.get(p.getUniqueId()).flag(PlayerData.DOUBLE_JUMP) && survival(p) && p.getAllowFlight() && !p.isOp()) {
            p.setAllowFlight(false);
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!survival(p) || p.getAllowFlight() || !p.isOnGround()) return;
        if (st.get(p.getUniqueId()).flag(PlayerData.DOUBLE_JUMP)) p.setAllowFlight(true);
    }

    @EventHandler
    public void onFlight(PlayerToggleFlightEvent e) {
        Player p = e.getPlayer();
        if (!e.isFlying() || !survival(p) || !st.get(p.getUniqueId()).flag(PlayerData.DOUBLE_JUMP)) return;
        e.setCancelled(true);
        p.setFlying(false);
        p.setAllowFlight(false);
        p.setVelocity(p.getLocation().getDirection().multiply(0.6).setY(0.9));
    }

    /** Runs every second. Particles are sent only to the player who enabled Mob Spotting. */
    public void spotTick() {
        double r = pl.getConfig().getDouble("mob-spot.radius", 24);
        int cap = pl.getConfig().getInt("mob-spot.max-mobs", 25);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!st.get(p.getUniqueId()).flag(PlayerData.MOB_SPOT)) continue;
            int n = 0;
            for (Entity en : p.getNearbyEntities(r, r, r)) {
                if (!(en instanceof Mob) || en.hasMetadata("NPC")) continue;
                p.spawnParticle(en instanceof Monster ? Particle.FLAME : Particle.END_ROD,
                        en.getLocation().add(0, en.getHeight() + 0.3, 0), 3, 0.1, 0.1, 0.1, 0.01);
                if (++n >= cap) break;
            }
        }
    }
}
