package com.craftwarmc.duels;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Copia completa del estado original de un jugador (inventario, armadura, XP, efectos, salud, ubicación...). */
public class PlayerSnapshot {
    private ItemStack[] storage;
    private ItemStack[] armor;
    private ItemStack offhand;
    private int heldSlot;
    private int level;
    private float exp;
    private double health;
    private int food;
    private float saturation;
    private float exhaustion;
    private int fireTicks;
    private int air;
    private List<PotionEffect> effects = new ArrayList<>();
    private GameMode gameMode = GameMode.SURVIVAL;
    private boolean allowFlight;
    private boolean flying;
    private Pos pos;

    public static PlayerSnapshot capture(Player p) {
        PlayerSnapshot s = new PlayerSnapshot();
        PlayerInventory inv = p.getInventory();
        s.storage = ItemUtil.cloneArray(inv.getStorageContents(), 36);
        s.armor = ItemUtil.cloneArray(inv.getArmorContents(), 4);
        ItemStack off = inv.getItemInOffHand();
        s.offhand = ItemUtil.isAir(off) ? null : off.clone();
        s.heldSlot = inv.getHeldItemSlot();
        s.level = p.getLevel();
        s.exp = p.getExp();
        s.health = p.getHealth();
        s.food = p.getFoodLevel();
        s.saturation = p.getSaturation();
        s.exhaustion = p.getExhaustion();
        s.fireTicks = p.getFireTicks();
        s.air = p.getRemainingAir();
        s.effects = new ArrayList<>(p.getActivePotionEffects());
        s.gameMode = p.getGameMode();
        s.allowFlight = p.getAllowFlight();
        s.flying = p.isFlying();
        s.pos = Pos.of(p.getLocation());
        return s;
    }

    /** Ubicación original (o el spawn del primer mundo si el mundo ya no existe). */
    public Location location() {
        Location l = pos == null ? null : pos.toLocation();
        if (l == null) l = Bukkit.getWorlds().get(0).getSpawnLocation();
        return l;
    }

    /** Restaura TODO. Si destination es null se usa la ubicación original. */
    public void apply(Player p, Location destination) {
        p.closeInventory();
        p.setItemOnCursor(null);
        PlayerInventory inv = p.getInventory();
        inv.clear();
        inv.setArmorContents(new ItemStack[4]);
        inv.setItemInOffHand(new ItemStack(Material.AIR));
        for (PotionEffect e : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(e.getType());

        inv.setStorageContents(ItemUtil.cloneArray(storage, 36));
        inv.setArmorContents(ItemUtil.cloneArray(armor, 4));
        inv.setItemInOffHand(offhand == null ? new ItemStack(Material.AIR) : offhand.clone());
        inv.setHeldItemSlot(Math.max(0, Math.min(8, heldSlot)));
        for (PotionEffect e : effects) p.addPotionEffect(e);

        p.setGameMode(gameMode);
        p.setAllowFlight(allowFlight);
        p.setFlying(allowFlight && flying);
        p.setLevel(0);
        p.setExp(0f);
        p.setLevel(level);
        p.setExp(Math.max(0f, Math.min(0.9999f, exp)));
        p.setFoodLevel(food);
        p.setSaturation(saturation);
        p.setExhaustion(exhaustion);
        p.setFireTicks(fireTicks);
        p.setRemainingAir(air);
        p.setFallDistance(0f);
        p.setVelocity(new Vector(0, 0, 0));
        double max = p.getMaxHealth();
        p.setHealth(Math.max(0.5, Math.min(health, max)));

        Location dest = destination != null ? destination : location();
        p.teleport(dest);
        p.updateInventory();
    }

    // ------------------------------------------------------------------ persistencia

    public YamlConfiguration toYaml() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("storage", new ArrayList<>(Arrays.asList(storage)));
        y.set("armor", new ArrayList<>(Arrays.asList(armor)));
        y.set("offhand", offhand);
        y.set("held-slot", heldSlot);
        y.set("level", level);
        y.set("exp", (double) exp);
        y.set("health", health);
        y.set("food", food);
        y.set("saturation", (double) saturation);
        y.set("exhaustion", (double) exhaustion);
        y.set("fire-ticks", fireTicks);
        y.set("air", air);
        y.set("effects", new ArrayList<>(effects));
        y.set("gamemode", gameMode.name());
        y.set("allow-flight", allowFlight);
        y.set("flying", flying);
        if (pos != null) pos.write(y, "location");
        return y;
    }

    public static PlayerSnapshot fromYaml(YamlConfiguration y) {
        PlayerSnapshot s = new PlayerSnapshot();
        s.storage = toItems(y.getList("storage"), 36);
        s.armor = toItems(y.getList("armor"), 4);
        s.offhand = y.getItemStack("offhand");
        s.heldSlot = y.getInt("held-slot");
        s.level = y.getInt("level");
        s.exp = (float) y.getDouble("exp");
        s.health = y.getDouble("health", 20.0);
        s.food = y.getInt("food", 20);
        s.saturation = (float) y.getDouble("saturation", 5.0);
        s.exhaustion = (float) y.getDouble("exhaustion");
        s.fireTicks = y.getInt("fire-ticks");
        s.air = y.getInt("air", 300);
        List<?> eff = y.getList("effects");
        if (eff != null) for (Object o : eff) if (o instanceof PotionEffect) s.effects.add((PotionEffect) o);
        try {
            s.gameMode = GameMode.valueOf(y.getString("gamemode", "SURVIVAL"));
        } catch (IllegalArgumentException ex) {
            s.gameMode = GameMode.SURVIVAL;
        }
        s.allowFlight = y.getBoolean("allow-flight");
        s.flying = y.getBoolean("flying");
        s.pos = Pos.read(y, "location");
        return s;
    }

    private static ItemStack[] toItems(List<?> list, int size) {
        ItemStack[] out = new ItemStack[size];
        if (list == null) return out;
        for (int i = 0; i < size && i < list.size(); i++) {
            Object o = list.get(i);
            if (o instanceof ItemStack) out[i] = (ItemStack) o;
        }
        return out;
    }
}
