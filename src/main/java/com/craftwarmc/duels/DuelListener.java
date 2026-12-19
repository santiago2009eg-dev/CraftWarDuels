package com.craftwarmc.duels;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.Event;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/** Reglas del combate: muerte, daño, límites, comandos, inventario bloqueado y recuperación al entrar. */
public class DuelListener implements Listener {
    private final CraftWarDuels plugin;

    public DuelListener(CraftWarDuels plugin) {
        this.plugin = plugin;
    }

    private DuelManager.Duel duel(Entity e) {
        return e instanceof Player ? plugin.getDuels().getDuel(e.getUniqueId()) : null;
    }

    private boolean rule(String key, boolean def) {
        return plugin.getConfig().getBoolean("rules." + key, def);
    }

    // ------------------------------------------------------------------ conexión

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        final UUID id = e.getPlayer().getUniqueId();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) plugin.getSnapshots().recoverIfPending(p);
        }, 5L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.getDuels().handleQuit(e.getPlayer());
    }

    // ------------------------------------------------------------------ chat aislado entre duelos

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent e) {
        DuelManager.Duel sd = plugin.getDuels().getDuel(e.getPlayer().getUniqueId());
        if (sd == null) return;
        // lo que escribe un duelista no lo ve quien está en OTRO duelo
        e.getRecipients().removeIf(r -> {
            DuelManager.Duel rd = plugin.getDuels().getDuel(r.getUniqueId());
            return rd != null && rd != sd;
        });
    }

    // ------------------------------------------------------------------ daño y muerte

    @EventHandler(priority = EventPriority.HIGH)
    public void onDamageByEntity(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Entity damager = e.getDamager();
        if (damager instanceof Projectile && ((Projectile) damager).getShooter() instanceof Entity) {
            damager = (Entity) ((Projectile) damager).getShooter();
        }
        if (!(damager instanceof Player)) return;
        DuelManager.Duel vd = duel(e.getEntity());
        DuelManager.Duel ad = duel(damager);
        if ((vd != null || ad != null) && vd != ad) e.setCancelled(true); // nadie externo interfiere
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player p = (Player) e.getEntity();
        DuelManager.Duel d = plugin.getDuels().getDuel(p.getUniqueId());
        if (d == null) return;
        if (d.getState() != DuelManager.State.FIGHTING) {
            e.setCancelled(true); // cuenta regresiva y fin del duelo: invulnerables
            return;
        }
        if (p.getHealth() - e.getFinalDamage() > 0) return;
        ItemStack main = p.getInventory().getItemInMainHand();
        ItemStack off = p.getInventory().getItemInOffHand();
        if (main.getType() == Material.TOTEM_OF_UNDYING || off.getType() == Material.TOTEM_OF_UNDYING) return; // deja actuar al tótem
        e.setCancelled(true);
        plugin.getDuels().handleLoser(p, false);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (plugin.getDuels().getDuel(p.getUniqueId()) == null) return;
        e.setKeepInventory(true);
        e.setKeepLevel(true);
        e.getDrops().clear();
        e.setDroppedExp(0);
        e.setDeathMessage(null);
        plugin.getDuels().handleRealDeath(p);
    }

    // ------------------------------------------------------------------ movimiento y límites

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        DuelManager.Duel d = duel(e.getPlayer());
        if (d == null || e.getTo() == null) return;
        Location from = e.getFrom();
        Location to = e.getTo();

        if (d.getState() == DuelManager.State.COUNTDOWN && rule("freeze-during-countdown", true)) {
            if (from.getX() != to.getX() || from.getZ() != to.getZ()) {
                Location nt = to.clone();
                nt.setX(from.getX());
                nt.setZ(from.getZ());
                e.setTo(nt);
            }
            return;
        }
        if (d.getState() == DuelManager.State.ENDING) return;
        if (from.getBlockX() == to.getBlockX() && from.getBlockY() == to.getBlockY() && from.getBlockZ() == to.getBlockZ()) return;
        Arena a = plugin.getArenas().get(d.getArenaName());
        if (a != null && !a.contains(to)) {
            e.setTo(from);
            plugin.send(e.getPlayer(), "duel.out-of-bounds");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        DuelManager.Duel d = duel(e.getPlayer());
        if (d == null || e.getTo() == null) return;
        switch (e.getCause()) {
            case ENDER_PEARL:
            case CHORUS_FRUIT:
                Arena a = plugin.getArenas().get(d.getArenaName());
                if (a != null && !a.contains(e.getTo())) {
                    e.setCancelled(true);
                    plugin.send(e.getPlayer(), "duel.out-of-bounds");
                }
                break;
            case COMMAND:
            case SPECTATE:
            case NETHER_PORTAL:
            case END_PORTAL:
            case END_GATEWAY:
                e.setCancelled(true);
                break;
            default:
                break;
        }
    }

    /** El teletransporte al lobby al terminar el duelo no puede ser cancelado por plugins de combate/PvP. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onLobbyTeleport(PlayerTeleportEvent e) {
        if (e.isCancelled() && plugin.getDuels().isForcingTeleport(e.getPlayer().getUniqueId())) {
            e.setCancelled(false);
        }
    }

    // ------------------------------------------------------------------ comandos

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (duel(p) == null || p.hasPermission("craftwarduels.bypass.commands")) return;
        String msg = e.getMessage().toLowerCase().trim();
        if (msg.startsWith("/")) msg = msg.substring(1);
        for (String allowed : plugin.getConfig().getStringList("rules.allowed-commands")) {
            String a = allowed.toLowerCase().trim();
            if (msg.equals(a) || msg.startsWith(a + " ")) return;
        }
        e.setCancelled(true);
        plugin.send(p, "duel.command-blocked");
    }

    // ------------------------------------------------------------------ objetos, bloques y hambre

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (duel(e.getPlayer()) != null && !rule("allow-drop", false)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (duel(e.getEntity()) != null && !rule("allow-pickup", false)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (duel(e.getPlayer()) != null && !rule("allow-block-break", false)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (duel(e.getPlayer()) != null && !rule("allow-block-place", false)) e.setCancelled(true);
    }

    /**
     * Telarañas: se pueden colocar aunque haya protección (WorldGuard, etc.), solo durante el combate.
     * Se registran y se borran solas al terminar el duelo.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlaceCobweb(BlockPlaceEvent e) {
        DuelManager.Duel d = duel(e.getPlayer());
        if (d == null || e.getBlockPlaced().getType() != Material.COBWEB) return;
        if (!rule("allow-cobweb", true)) return;
        if (d.getState() != DuelManager.State.FIGHTING) { e.setCancelled(true); return; }
        Arena a = plugin.getArenas().get(d.getArenaName());
        if (a != null && !a.contains(e.getBlockPlaced().getLocation())) { e.setCancelled(true); return; }
        if (!plugin.getDuels().addWeb(d, e.getBlockReplacedState(), e.getBlockPlaced())) {
            e.setCancelled(true);
            plugin.send(e.getPlayer(), "duel.cobweb-limit");
            return;
        }
        e.setCancelled(false);
        e.setBuild(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onUseCobweb(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getItem() == null) return;
        if (e.getItem().getType() != Material.COBWEB) return;
        DuelManager.Duel d = duel(e.getPlayer());
        if (d == null || d.getState() != DuelManager.State.FIGHTING || !rule("allow-cobweb", true)) return;
        e.setUseItemInHand(Event.Result.ALLOW); // una protección no debe bloquear el item
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBreakCobweb(BlockBreakEvent e) {
        DuelManager.Duel d = duel(e.getPlayer());
        if (d == null || e.getBlock().getType() != Material.COBWEB) return;
        if (!plugin.getDuels().hasWeb(d, e.getBlock())) return; // solo las telarañas de TU duelo
        e.setCancelled(false);
        e.setDropItems(false);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent e) {
        if (duel(e.getPlayer()) != null && !rule("allow-block-place", false)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        if (duel(e.getPlayer()) != null && !rule("allow-block-break", false)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) {
        HumanEntity h = e.getEntity();
        if (duel(h) != null && !rule("hunger", false)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (duel(e.getPlayer()) != null && rule("lock-offhand", false)) e.setCancelled(true);
    }

    // ------------------------------------------------------------------ inventario bloqueado

    private boolean isArmor(ItemStack it) {
        if (it == null) return false;
        String n = it.getType().name();
        return n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS")
                || n.endsWith("_BOOTS") || it.getType() == Material.ELYTRA;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (e.getInventory().getHolder() instanceof CwMenu) return;
        if (duel(e.getWhoClicked()) == null) return;
        boolean lockArmor = rule("lock-armor", true);
        boolean lockOff = rule("lock-offhand", false);

        if (e.getClickedInventory() != null && e.getClickedInventory().getType() == InventoryType.CRAFTING) {
            e.setCancelled(true); // ni cuadrícula de crafteo ni resultado: nada externo entra a la partida
            return;
        }
        if (lockArmor && e.getSlotType() == InventoryType.SlotType.ARMOR) { e.setCancelled(true); return; }
        if (lockArmor && e.isShiftClick() && isArmor(e.getCurrentItem())) { e.setCancelled(true); return; }
        if (lockOff) {
            if (e.getClick() == ClickType.SWAP_OFFHAND) { e.setCancelled(true); return; }
            if (e.getClickedInventory() != null && e.getClickedInventory().getType() == InventoryType.PLAYER && e.getSlot() == 40) {
                e.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (e.getInventory().getHolder() instanceof CwMenu) return;
        if (duel(e.getWhoClicked()) == null) return;
        if (e.getInventory().getType() != InventoryType.CRAFTING) return;
        for (int raw : e.getRawSlots()) {
            if (raw <= 4 || (rule("lock-armor", true) && raw <= 8) || (rule("lock-offhand", false) && raw == 45)) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent e) {
        if (!(e.getPlayer() instanceof Player)) return;
        if (e.getInventory().getHolder() instanceof CwMenu) return;
        if (duel(e.getPlayer()) == null) return;
        InventoryType t = e.getInventory().getType();
        if (t != InventoryType.CRAFTING && t != InventoryType.PLAYER) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (duel(e.getPlayer()) == null || !rule("lock-armor", true)) return;
        if (isArmor(e.getItem())) e.setCancelled(true); // evita equiparse con clic derecho
    }
}
