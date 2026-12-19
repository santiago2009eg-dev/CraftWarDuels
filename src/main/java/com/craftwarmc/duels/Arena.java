package com.craftwarmc.duels;

import org.bukkit.Location;

/** Arena de duelos. */
public class Arena {
    private final String name;
    private boolean enabled;
    private Pos spawn1, spawn2, exit, pos1, pos2;
    private DuelManager.Duel current; // duelo que la está usando (solo en memoria)

    public Arena(String name) {
        this.name = name;
    }

    public String getName() { return name; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public Pos getSpawn1() { return spawn1; }
    public Pos getSpawn2() { return spawn2; }
    public Pos getExit() { return exit; }
    public Pos getPos1() { return pos1; }
    public Pos getPos2() { return pos2; }
    public void setSpawn1(Pos p) { spawn1 = p; }
    public void setSpawn2(Pos p) { spawn2 = p; }
    public void setExit(Pos p) { exit = p; }
    public void setPos1(Pos p) { pos1 = p; }
    public void setPos2(Pos p) { pos2 = p; }
    public DuelManager.Duel getCurrent() { return current; }
    public void setCurrent(DuelManager.Duel d) { current = d; }

    public boolean isReady() {
        return spawn1 != null && spawn2 != null && spawn1.toLocation() != null && spawn2.toLocation() != null;
    }

    public boolean isFree() {
        return enabled && isReady(); // la arena es compartida: varios duelos a la vez
    }

    public boolean hasBounds() {
        return pos1 != null && pos2 != null;
    }

    /** true si la ubicación está dentro de los límites (o si no hay límites configurados). */
    public boolean contains(Location l) {
        if (!hasBounds()) return true;
        if (l.getWorld() == null || !l.getWorld().getName().equals(pos1.world)) return false;
        double minX = Math.min(pos1.x, pos2.x), maxX = Math.max(pos1.x, pos2.x) + 1;
        double minY = Math.min(pos1.y, pos2.y), maxY = Math.max(pos1.y, pos2.y) + 1;
        double minZ = Math.min(pos1.z, pos2.z), maxZ = Math.max(pos1.z, pos2.z) + 1;
        return l.getX() >= minX && l.getX() <= maxX
                && l.getY() >= minY && l.getY() <= maxY + 40 // margen vertical para saltos/enderpearls
                && l.getZ() >= minZ && l.getZ() <= maxZ;
    }
}
