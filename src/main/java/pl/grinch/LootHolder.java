package pl.grinch;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/** Znacznik okienka edycji lootu (/grinch crate loot <tabela> gui). */
public class LootHolder implements InventoryHolder {
    public final String table;
    public Inventory inventory;

    public LootHolder(String table) { this.table = table; }

    @Override
    public Inventory getInventory() { return inventory; }
}
