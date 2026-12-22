package pl.grinch;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.Vector;

public class FigureListener implements Listener {
    private final GrinchPlugin plugin;

    public FigureListener(GrinchPlugin plugin) { this.plugin = plugin; }

    /** Blokuje podejscie blizej niz pushRange (domyslnie 0.5 bloku) i odpycha gracza. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location to = e.getTo(), from = e.getFrom();
        if (to == null || (from.getX() == to.getX() && from.getY() == to.getY() && from.getZ() == to.getZ())) return;
        Player p = e.getPlayer();
        if (p.hasPermission("grinch.bypass")) return;
        for (Figure f : plugin.figures.values()) {
            if (!f.push) continue;
            double dTo = f.footprintDistance(to);
            if (dTo >= f.pushRange) continue;
            double dFrom = f.footprintDistance(from);
            if (dTo < dFrom) {
                Location back = from.clone();
                back.setYaw(to.getYaw());
                back.setPitch(to.getPitch());
                e.setTo(back);
                Vector o = f.outward(from).multiply(0.3);
                o.setY(0.1);
                p.setVelocity(o);
                return;
            }
        }
    }

    @EventHandler
    public void onRightClick(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Figure f = plugin.interactionOwner.get(e.getRightClicked().getUniqueId());
        if (f == null) return;
        e.setCancelled(true);
        f.click(e.getPlayer());
    }

    @EventHandler
    public void onLeftClick(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p)) return;
        Figure f = plugin.interactionOwner.get(e.getEntity().getUniqueId());
        if (f == null) return;
        e.setCancelled(true);
        f.click(p);
    }
}
