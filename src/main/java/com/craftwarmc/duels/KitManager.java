package com.craftwarmc.duels;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

public class KitManager {
    private final CraftWarDuels plugin;
    private final File file;
    private final Map<String, Kit> kits = new LinkedHashMap<>();
    private final Map<UUID, String> editing = new HashMap<>();
    private final Random random = new Random();

    public KitManager(CraftWarDuels plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "kits.yml");
    }

    public void load() {
        kits.clear();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = y.getConfigurationSection("kits");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            ConfigurationSection ks = sec.getConfigurationSection(key);
            if (ks != null) kits.put(key.toLowerCase(), Kit.load(key, ks));
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        ConfigurationSection sec = y.createSection("kits");
        for (Kit k : kits.values()) k.save(sec.createSection(k.getName()));
        try {
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("No se pudo guardar kits.yml: " + ex.getMessage());
        }
    }

    public Kit get(String name) {
        return name == null ? null : kits.get(name.toLowerCase());
    }

    public List<Kit> all() {
        return new ArrayList<>(kits.values());
    }

    public Kit create(String name, Player from) {
        if (kits.containsKey(name.toLowerCase())) return null;
        Kit k = new Kit(name);
        k.captureFrom(from);
        kits.put(name.toLowerCase(), k);
        save();
        return k;
    }

    public boolean delete(String name) {
        boolean r = kits.remove(name.toLowerCase()) != null;
        if (r) save();
        return r;
    }

    /** Kit para un duelo según config (nombre fijo o "random"). Devuelve null si no hay kits activos. */
    public Kit pick() {
        String def = plugin.getConfig().getString("default-kit", "random");
        if (def != null && !def.equalsIgnoreCase("random")) {
            Kit k = get(def);
            if (k != null && k.isEnabled()) return k;
        }
        List<Kit> enabled = new ArrayList<>();
        for (Kit k : kits.values()) if (k.isEnabled()) enabled.add(k);
        if (enabled.isEmpty()) return null;
        return enabled.get(random.nextInt(enabled.size()));
    }

    // ------------------------------------------------------------------ edición con respaldo

    public boolean isEditing(UUID id) {
        return editing.containsKey(id);
    }

    public String editingKit(UUID id) {
        return editing.get(id);
    }

    /** Carga el kit en el inventario del admin guardando antes su inventario original. */
    public boolean startEdit(Player p, Kit kit) {
        if (editing.containsKey(p.getUniqueId())) return false;
        if (!plugin.getSnapshots().save(p)) return false;
        editing.put(p.getUniqueId(), kit.getName());
        kit.apply(p);
        return true;
    }

    /** Guarda el inventario actual en el kit y restaura el del admin. */
    public boolean finishEdit(Player p) {
        String name = editing.remove(p.getUniqueId());
        if (name == null) return false;
        Kit k = get(name);
        if (k != null) {
            k.captureFrom(p);
            save();
        }
        plugin.getSnapshots().restore(p, null);
        return true;
    }

    public boolean cancelEdit(Player p) {
        if (editing.remove(p.getUniqueId()) == null) return false;
        plugin.getSnapshots().restore(p, null);
        return true;
    }
}
