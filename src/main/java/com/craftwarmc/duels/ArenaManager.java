package com.craftwarmc.duels;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ArenaManager {
    private final CraftWarDuels plugin;
    private final File file;
    private Map<String, Arena> arenas = new LinkedHashMap<>();

    public ArenaManager(CraftWarDuels plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "arenas.yml");
    }

    /** Carga arenas.yml conservando el estado "en uso" de las arenas con duelos activos. */
    public void load() {
        Map<String, Arena> old = arenas;
        Map<String, Arena> fresh = new LinkedHashMap<>();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = y.getConfigurationSection("arenas");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ConfigurationSection s = sec.getConfigurationSection(key);
                if (s == null) continue;
                Arena a = new Arena(key);
                a.setEnabled(s.getBoolean("enabled", false));
                a.setSpawn1(Pos.read(s, "spawn1"));
                a.setSpawn2(Pos.read(s, "spawn2"));
                a.setExit(Pos.read(s, "exit"));
                a.setPos1(Pos.read(s, "pos1"));
                a.setPos2(Pos.read(s, "pos2"));
                Arena prev = old.get(key.toLowerCase());
                if (prev != null) a.setCurrent(prev.getCurrent());
                fresh.put(key.toLowerCase(), a);
            }
        }
        // arenas en uso que ya no estén en el archivo se conservan en memoria hasta que termine el duelo
        for (Map.Entry<String, Arena> e : old.entrySet()) {
            if (!fresh.containsKey(e.getKey()) && plugin.getDuels() != null && plugin.getDuels().usesArena(e.getKey())) fresh.put(e.getKey(), e.getValue());
        }
        arenas = fresh;
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        ConfigurationSection sec = y.createSection("arenas");
        for (Arena a : arenas.values()) {
            ConfigurationSection s = sec.createSection(a.getName());
            s.set("enabled", a.isEnabled());
            if (a.getSpawn1() != null) a.getSpawn1().write(s, "spawn1");
            if (a.getSpawn2() != null) a.getSpawn2().write(s, "spawn2");
            if (a.getExit() != null) a.getExit().write(s, "exit");
            if (a.getPos1() != null) a.getPos1().write(s, "pos1");
            if (a.getPos2() != null) a.getPos2().write(s, "pos2");
        }
        try {
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("No se pudo guardar arenas.yml: " + ex.getMessage());
        }
    }

    public Arena get(String name) {
        return name == null ? null : arenas.get(name.toLowerCase());
    }

    public List<Arena> all() {
        return new ArrayList<>(arenas.values());
    }

    public Arena create(String name) {
        if (arenas.containsKey(name.toLowerCase())) return null;
        Arena a = new Arena(name);
        arenas.put(name.toLowerCase(), a);
        save();
        return a;
    }

    public boolean delete(String name) {
        Arena a = get(name);
        if (a == null || plugin.getDuels().usesArena(name)) return false;
        arenas.remove(name.toLowerCase());
        save();
        return true;
    }

    /** Primera arena libre y lista (nunca dos duelos en la misma). */
    public Arena findFree() {
        for (Arena a : arenas.values()) if (a.isFree()) return a;
        return null;
    }

    public void release(String name) {
        Arena a = get(name);
        if (a != null) a.setCurrent(null);
    }
}
