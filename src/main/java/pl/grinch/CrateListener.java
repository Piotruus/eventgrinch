package pl.grinch;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;

import java.util.ArrayList;
import java.util.List;

public class CrateListener implements Listener {
    private final GrinchPlugin pl;
    private final NamespacedKey weightKey;

    public CrateListener(GrinchPlugin pl) {
        this.pl = pl;
        this.weightKey = new NamespacedKey(pl, "loot_w");
    }

    /** Postawienie skrzynki z ekwipunku: PPM w blok -> skrzynka spada, trzesie sie i sie otwiera. */
    @EventHandler
    public void onPlace(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack hand = e.getItem();
        String table = pl.crateTableOf(hand);
        if (table == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        Block clicked = e.getClickedBlock();
        if (clicked == null) return;
        Block target = clicked.getRelative(e.getBlockFace());
        Location loc = target.getLocation().add(0.5, 0, 0.5);
        loc.setYaw(p.getLocation().getYaw() + 180);
        if (pl.startShow(loc, p, table, null, null, false)) hand.setAmount(hand.getAmount() - 1);
    }

    /** Zamkniecie okienka edycji lootu -> zapis itemow do tabeli. */
    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof LootHolder h)) return;
        Loot.Table t = pl.tables.get(h.table);
        if (t == null) return;
        List<Loot.Entry> keep = new ArrayList<>();
        for (Loot.Entry en : t.entries) if (!en.type.equals("item")) keep.add(en);
        List<Loot.Entry> items = new ArrayList<>();
        for (ItemStack it : e.getInventory().getContents()) {
            if (it == null || it.getType().isAir()) continue;
            ItemStack clean = it.clone();
            ItemMeta m = clean.getItemMeta();
            int w = 1;
            if (m != null) {
                Integer stored = m.getPersistentDataContainer().get(weightKey, PersistentDataType.INTEGER);
                if (stored != null) {
                    w = Math.max(1, stored);
                    m.getPersistentDataContainer().remove(weightKey);
                    List<Component> lore = m.lore();
                    if (lore != null && !lore.isEmpty()) {
                        lore = new ArrayList<>(lore);
                        lore.remove(lore.size() - 1);
                        m.lore(lore.isEmpty() ? null : lore);
                    }
                    clean.setItemMeta(m);
                }
            }
            Loot.Entry en = new Loot.Entry();
            en.type = "item"; en.weight = w; en.item = clean;
            items.add(en);
        }
        t.entries.clear();
        t.entries.addAll(items);
        t.entries.addAll(keep);
        pl.saveTables();
        e.getPlayer().sendMessage("§aZapisano loot tabeli §e" + h.table + "§a: " + items.size() + " itemów (+" + keep.size() + " komend).");
    }

    /** Otwiera okienko z itemami tabeli (waga w lore, zapamietana w PDC). */
    public void openGui(Player p, Loot.Table t) {
        LootHolder h = new LootHolder(t.name);
        Inventory inv = org.bukkit.Bukkit.createInventory(h, 54, Component.text("Loot: " + t.name));
        h.inventory = inv;
        for (Loot.Entry en : t.entries) {
            if (!en.type.equals("item") || en.item == null) continue;
            ItemStack it = en.item.clone();
            ItemMeta m = it.getItemMeta();
            List<Component> lore = m.lore() == null ? new ArrayList<>() : new ArrayList<>(m.lore());
            lore.add(GrinchPlugin.legacy("§7Waga: §e" + en.weight));
            m.lore(lore);
            m.getPersistentDataContainer().set(weightKey, PersistentDataType.INTEGER, en.weight);
            it.setItemMeta(m);
            if (inv.firstEmpty() >= 0) inv.addItem(it);
        }
        p.openInventory(inv);
        p.sendMessage("§7Wkładaj/wyjmuj itemy. Nowe mają wagę 1 (zmiana: §e/grinch crate loot " + t.name + " weight <nr> <waga>§7). Zamknij okno, aby zapisać.");
    }
}
