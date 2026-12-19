package com.craftwarmc.duels;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Clic derecho en un NPC = abrir el menú de duelos. */
public class NpcListener implements Listener {
    private final CraftWarDuels plugin;
    private final Map<UUID, Long> cooldown = new HashMap<>();

    public NpcListener(CraftWarDuels plugin) {
        this.plugin = plugin;
    }

    // Mobs normales
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEntityEvent e) {
        handle(e.getPlayer(), e.getRightClicked(), e.getHand(), e);
    }

    // Armor stands: Bukkit NO entrega este evento a los listeners de PlayerInteractEntityEvent
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteractAt(PlayerInteractAtEntityEvent e) {
        handle(e.getPlayer(), e.getRightClicked(), e.getHand(), e);
    }

    private void handle(Player p, Entity ent, EquipmentSlot hand, PlayerInteractEntityEvent e) {
        if (!plugin.getNpcs().isNpc(ent)) return;
        e.setCancelled(true);
        if (hand != EquipmentSlot.HAND) return;
        long now = System.currentTimeMillis();
        Long last = cooldown.get(p.getUniqueId());
        if (last != null && now - last < 300) return;
        cooldown.put(p.getUniqueId(), now);
        if (!p.hasPermission("craftwarduels.use")) {
            plugin.send(p, "no-permission");
            return;
        }
        if (plugin.getDuels().isInDuel(p.getUniqueId())) {
            plugin.send(p, "duel.in-duel");
            return;
        }
        plugin.getMenuManager().openMain(p);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent e) {
        if (plugin.getNpcs().isNpc(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onManipulate(PlayerArmorStandManipulateEvent e) {
        if (plugin.getNpcs().isNpc(e.getRightClicked())) e.setCancelled(true);
    }
}
