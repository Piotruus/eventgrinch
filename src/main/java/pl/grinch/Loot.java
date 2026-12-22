package pl.grinch;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Tabele lootu skrzynek: itemy i komendy z waga (szansa). */
public final class Loot {
    private Loot() {}

    public static class Entry {
        public String type = "item";            // item | cmd
        public int weight = 1;
        public ItemStack item;                  // dla item (nagroda) i cmd (ikona, opcjonalnie)
        public String mode = "console";         // console | player
        public String command = "";
        public String label = "";

        public ItemStack icon() {
            if (item != null && !item.getType().isAir()) { ItemStack c = item.clone(); c.setAmount(1); return c; }
            ItemStack p = new ItemStack(Material.PAPER);
            ItemMeta m = p.getItemMeta();
            m.setItemModel(new NamespacedKey("event", "gift_gold"));
            p.setItemMeta(m);
            return p;
        }

        public String displayLabel() {
            if (!label.isEmpty()) return label;
            if (type.equals("item") && item != null) {
                ItemMeta m = item.getItemMeta();
                String n = (m != null && m.hasDisplayName())
                        ? LegacyComponentSerializer.legacySection().serialize(m.displayName())
                        : pretty(item.getType().name());
                return (item.getAmount() > 1 ? item.getAmount() + "x " : "") + n;
            }
            return "Niespodzianka";
        }

        public String describe() {
            return type.equals("item") ? "item: " + displayLabel() : "cmd(" + mode + "): " + command + (label.isEmpty() ? "" : " [" + label + "]");
        }
    }

    public static class Table {
        public final String name;
        public final List<Entry> entries = new ArrayList<>();
        public int rolls = 1;
        public String anim = "random";          // santa | carousel | storm | random

        public Table(String name) { this.name = name; }

        public Entry pick(Random r) {
            int total = 0;
            for (Entry e : entries) total += Math.max(1, e.weight);
            int x = r.nextInt(total);
            for (Entry e : entries) { x -= Math.max(1, e.weight); if (x < 0) return e; }
            return entries.get(0);
        }
    }

    public static String pretty(String enumName) {
        StringBuilder sb = new StringBuilder();
        for (String w : enumName.toLowerCase().split("_")) {
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }
}
