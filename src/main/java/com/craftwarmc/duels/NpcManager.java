package com.craftwarmc.duels;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * NPCs propios (sin Citizens): entidades reales sin IA, invulnerables y persistentes en npcs.yml.
 * Tipo PLAYER = armor stand con la cabeza (skin) del jugador indicado y equipamiento configurable.
 * Cualquier otro tipo es una entidad normal (VILLAGER, ZOMBIE, etc.) sin IA.
 */
public class NpcManager {

    public static class Npc {
        String id;
        Pos pos;
        String name;
        String type = "PLAYER";
        String skin = "Notch";
        final Map<String, String> equipment = new LinkedHashMap<>();
        UUID entity;

        public String getId() { return id; }
        public Pos getPos() { return pos; }
        public String getName() { return name; }
        public String getType() { return type; }
        public String getSkin() { return skin; }
    }

    private final CraftWarDuels plugin;
    private final File file;
    private final NamespacedKey key;
    private final Map<String, Npc> npcs = new LinkedHashMap<>();
    private final Map<String, ItemStack> headCache = new HashMap<>();
    private BukkitTask task;

    public NpcManager(CraftWarDuels plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "npcs.yml");
        this.key = new NamespacedKey(plugin, "duel_npc");
    }

    public void start() {
        ensureAll();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::ensureAll, 100L, 100L);
    }

    public void shutdown() {
        if (task != null) task.cancel();
        removeAllEntities();
    }

    public void reload() {
        removeAllEntities();
        headCache.clear();
        load();
        ensureAll();
    }

    // ------------------------------------------------------------------ persistencia

    public void load() {
        npcs.clear();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = y.getConfigurationSection("npcs");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(id);
            if (s == null) continue;
            Npc n = new Npc();
            n.id = id;
            n.pos = Pos.read(s, "location");
            if (n.pos == null) continue;
            n.name = s.getString("name", "&c&lDUELOS");
            n.type = s.getString("type", "PLAYER");
            n.skin = s.getString("skin", "Notch");
            ConfigurationSection eq = s.getConfigurationSection("equipment");
            if (eq != null) for (String k : eq.getKeys(false)) n.equipment.put(k, eq.getString(k));
            npcs.put(id.toLowerCase(), n);
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        ConfigurationSection sec = y.createSection("npcs");
        for (Npc n : npcs.values()) {
            ConfigurationSection s = sec.createSection(n.id);
            n.pos.write(s, "location");
            s.set("name", n.name);
            s.set("type", n.type);
            s.set("skin", n.skin);
            ConfigurationSection eq = s.createSection("equipment");
            for (Map.Entry<String, String> e : n.equipment.entrySet()) eq.set(e.getKey(), e.getValue());
        }
        try {
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("No se pudo guardar npcs.yml: " + ex.getMessage());
        }
    }

    // ------------------------------------------------------------------ API

    public List<Npc> all() {
        return new ArrayList<>(npcs.values());
    }

    public Npc get(String id) {
        return id == null ? null : npcs.get(id.toLowerCase());
    }

    public Npc create(Location at, String name) {
        int i = 1;
        while (npcs.containsKey("npc" + i)) i++;
        Npc n = new Npc();
        n.id = "npc" + i;
        n.pos = Pos.of(at);
        n.name = (name == null || name.isEmpty()) ? "&c&lDUELOS" : name;
        n.equipment.put("chestplate", "DIAMOND_CHESTPLATE");
        n.equipment.put("leggings", "DIAMOND_LEGGINGS");
        n.equipment.put("boots", "DIAMOND_BOOTS");
        n.equipment.put("hand", "DIAMOND_SWORD");
        npcs.put(n.id.toLowerCase(), n);
        save();
        spawn(n);
        return n;
    }

    public boolean remove(String id) {
        Npc n = npcs.remove(id.toLowerCase());
        if (n == null) return false;
        removeEntity(n);
        headCache.remove(n.id);
        save();
        return true;
    }

    public Npc nearest(Location l, double radius) {
        Npc best = null;
        double bestD = radius * radius;
        for (Npc n : npcs.values()) {
            if (!n.pos.world.equals(l.getWorld().getName())) continue;
            double dx = n.pos.x - l.getX(), dy = n.pos.y - l.getY(), dz = n.pos.z - l.getZ();
            double d = dx * dx + dy * dy + dz * dz;
            if (d <= bestD) {
                bestD = d;
                best = n;
            }
        }
        return best;
    }

    public void setName(Npc n, String name) { n.name = name; save(); respawn(n); }
    public void setSkin(Npc n, String skin) { n.skin = skin; headCache.remove(n.id); save(); respawn(n); }

    public boolean setType(Npc n, String type) {
        String t = type.toUpperCase();
        if (!t.equals("PLAYER")) {
            try {
                EntityType et = EntityType.valueOf(t);
                if (!et.isSpawnable() || !et.isAlive()) return false;
            } catch (IllegalArgumentException ex) {
                return false;
            }
        }
        n.type = t;
        save();
        respawn(n);
        return true;
    }

    public boolean isNpc(Entity e) {
        return e != null && e.getPersistentDataContainer().has(key, PersistentDataType.STRING);
    }

    public Npc npcOf(Entity e) {
        if (e == null) return null;
        String id = e.getPersistentDataContainer().get(key, PersistentDataType.STRING);
        return id == null ? null : get(id);
    }

    // ------------------------------------------------------------------ entidades

    private void respawn(Npc n) {
        removeEntity(n);
        spawn(n);
    }

    public void ensureAll() {
        for (Npc n : npcs.values()) {
            Entity e = n.entity == null ? null : Bukkit.getEntity(n.entity);
            if (e != null && e.isValid()) continue;
            spawn(n);
        }
    }

    private void removeEntity(Npc n) {
        if (n.entity != null) {
            Entity e = Bukkit.getEntity(n.entity);
            if (e != null) e.remove();
            n.entity = null;
        }
    }

    private void removeAllEntities() {
        for (Npc n : npcs.values()) removeEntity(n);
    }

    private void spawn(Npc n) {
        Location loc = n.pos.toLocation();
        if (loc == null) return;
        World w = loc.getWorld();
        if (!w.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) return; // se creará cuando cargue el chunk
        Entity e;
        try {
            if (n.type.equalsIgnoreCase("PLAYER")) {
                ArmorStand as = w.spawn(loc, ArmorStand.class);
                as.setArms(true);
                as.setBasePlate(false);
                as.setSmall(false);
                as.setGravity(false);
                EntityEquipment eq = as.getEquipment();
                if (eq != null) {
                    eq.setHelmet(head(n));
                    eq.setChestplate(item(n, "chestplate"));
                    eq.setLeggings(item(n, "leggings"));
                    eq.setBoots(item(n, "boots"));
                    eq.setItemInMainHand(item(n, "hand"));
                    eq.setItemInOffHand(item(n, "offhand"));
                }
                e = as;
            } else {
                e = w.spawnEntity(loc, EntityType.valueOf(n.type.toUpperCase()));
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("No se pudo crear el NPC " + n.id + ": " + ex.getMessage());
            return;
        }
        e.setCustomName(Text.color(n.name));
        e.setCustomNameVisible(true);
        e.setInvulnerable(true);
        e.setSilent(true);
        e.setPersistent(false); // no se guarda en el chunk: el plugin lo vuelve a crear (evita duplicados)
        e.getPersistentDataContainer().set(key, PersistentDataType.STRING, n.id);
        if (e instanceof LivingEntity) {
            LivingEntity le = (LivingEntity) e;
            le.setAI(false);
            le.setCollidable(false);
            le.setCanPickupItems(false);
            le.setRemoveWhenFarAway(false);
        }
        if (e instanceof Mob) ((Mob) e).setTarget(null);
        e.setGravity(false);
        e.teleport(loc);
        n.entity = e.getUniqueId();
    }

    private ItemStack item(Npc n, String slot) {
        String m = n.equipment.get(slot);
        if (m == null || m.isEmpty()) return null;
        Material mat = Material.matchMaterial(m);
        return mat == null ? null : new ItemStack(mat);
    }

    private ItemStack head(Npc n) {
        ItemStack cached = headCache.get(n.id);
        if (cached != null) return cached.clone();
        ItemStack it = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) it.getItemMeta();
        if (meta != null) {
            meta.setOwningPlayer(Bukkit.getOfflinePlayer(n.skin));
            it.setItemMeta(meta);
        }
        headCache.put(n.id, it);
        return it.clone();
    }
}
