package com.craftwarmc.duels;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Pide un texto por chat a un administrador (para nombres de arenas/kits/efectos desde los menús). */
public class ChatInput implements Listener {
    private final CraftWarDuels plugin;
    private final Map<UUID, Consumer<String>> pending = new ConcurrentHashMap<>();

    public ChatInput(CraftWarDuels plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void prompt(Player p, String what, Consumer<String> callback) {
        p.closeInventory();
        pending.put(p.getUniqueId(), callback);
        plugin.send(p, "admin.input-prompt", "%what%", what);
    }

    public void clear() {
        pending.clear();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        Consumer<String> cb = pending.remove(e.getPlayer().getUniqueId());
        if (cb == null) return;
        e.setCancelled(true);
        final String text = e.getMessage().trim();
        final Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (text.equalsIgnoreCase("cancelar") || text.equalsIgnoreCase("cancel")) {
                plugin.send(p, "admin.input-cancelled");
            } else if (p.isOnline() && p.hasPermission("craftwarduels.admin")) {
                cb.accept(text);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        pending.remove(e.getPlayer().getUniqueId());
    }
}
