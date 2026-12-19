package com.craftwarmc.duels;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;

/** Holder de todos los menús del plugin: cada slot tiene una acción (texto) asociada. */
public class CwMenu implements InventoryHolder {

    public enum Type { MAIN, FRIENDS, ADMIN, ADMIN_NPCS, ADMIN_ARENAS, ADMIN_ARENA, ADMIN_KITS, ADMIN_KIT, ADMIN_DUELS, ADMIN_CONFIG }

    private final Type type;
    private final String data;
    private final int page;
    private Inventory inventory;
    private final Map<Integer, String> actions = new HashMap<>();

    public CwMenu(Type type, String data, int page) {
        this.type = type;
        this.data = data;
        this.page = page;
    }

    public Type getType() { return type; }
    public String getData() { return data; }
    public int getPage() { return page; }
    public void setInventory(Inventory inventory) { this.inventory = inventory; }
    public void action(int slot, String action) { actions.put(slot, action); }
    public String actionAt(int slot) { return actions.get(slot); }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
