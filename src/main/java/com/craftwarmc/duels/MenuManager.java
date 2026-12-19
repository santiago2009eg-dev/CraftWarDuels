package com.craftwarmc.duels;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Todos los menús GUI (jugadores y administración). */
public class MenuManager {
    private static final String ADMIN_PERM = "craftwarduels.admin";

    // clave, etiqueta, paso, mínimo
    private static final Object[][] NUMERIC = {
            {"countdown-seconds", "Cuenta regresiva (s)", 1, 0},
            {"max-duration-seconds", "Duración máxima (s, 0 = sin límite)", 30, 0},
            {"end-delay-seconds", "Espera al terminar (s)", 1, 0},
            {"invite-expire-seconds", "Expiración de invitaciones (s)", 5, 5},
    };
    // clave, etiqueta
    private static final String[][] BOOLS = {
            {"rules.lock-armor", "Bloquear armadura"},
            {"rules.lock-offhand", "Bloquear mano secundaria"},
            {"rules.allow-drop", "Permitir tirar objetos"},
            {"rules.allow-pickup", "Permitir recoger objetos"},
            {"rules.allow-block-break", "Permitir romper bloques"},
            {"rules.allow-block-place", "Permitir colocar bloques"},
            {"rules.allow-cobweb", "Permitir telarañas (se borran al final)"},
            {"rules.hunger", "El hambre baja en duelo"},
            {"rules.freeze-during-countdown", "Congelar en cuenta regresiva"},
            {"rewards.enabled", "Recompensas al ganador"},
            {"use-exit-location", "Volver a la salida de la arena"},
    };

    private final CraftWarDuels plugin;

    public MenuManager(CraftWarDuels plugin) {
        this.plugin = plugin;
    }

    private ConfigurationSection menuCfg(String path) {
        return plugin.getMenus().getConfigurationSection(path);
    }

    private String title(String path, String... pairs) {
        return Text.color(Text.replace(plugin.getMenus().getString(path, "&8Menú"), pairs));
    }

    private CwMenu create(CwMenu.Type type, String data, int page, String title, int size) {
        CwMenu menu = new CwMenu(type, data, page);
        Inventory inv = Bukkit.createInventory(menu, size, title);
        menu.setInventory(inv);
        return menu;
    }

    private void set(CwMenu menu, int slot, ItemStack item, String action) {
        if (slot < 0 || slot >= menu.getInventory().getSize()) return;
        menu.getInventory().setItem(slot, item);
        if (action != null) menu.action(slot, action);
    }

    private int normalize(int size) {
        size = Math.max(9, Math.min(54, size));
        return (size / 9) * 9;
    }

    // ================================================================== MENÚ DE JUGADORES

    public void openMain(Player p) {
        ConfigurationSection m = menuCfg("main");
        if (m == null) return;
        int size = normalize(m.getInt("size", 27));
        CwMenu menu = create(CwMenu.Type.MAIN, null, 0, Text.color(m.getString("title", "&8Duelos")), size);
        ConfigurationSection filler = m.getConfigurationSection("filler");
        if (filler != null) {
            ItemStack f = ItemUtil.fromConfig(filler);
            for (int i = 0; i < size; i++) menu.getInventory().setItem(i, f);
        }
        for (String key : new String[]{"search", "friend", "close"}) {
            ConfigurationSection s = m.getConfigurationSection("items." + key);
            if (s == null) continue;
            set(menu, s.getInt("slot"), ItemUtil.fromConfig(s), key);
        }
        p.openInventory(menu.getInventory());
    }

    public void openFriends(Player p, int page) {
        ConfigurationSection m = menuCfg("friends");
        if (m == null) return;
        List<Player> candidates = new ArrayList<>();
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (o.getUniqueId().equals(p.getUniqueId())) continue;
            if (plugin.getDuels().isBusy(o.getUniqueId())) continue;
            candidates.add(o);
        }
        candidates.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
        int perPage = 45;
        int pages = Math.max(1, (candidates.size() + perPage - 1) / perPage);
        page = Math.max(0, Math.min(page, pages - 1));

        CwMenu menu = create(CwMenu.Type.FRIENDS, null, page, Text.color(m.getString("title", "&8Retar")), 54);
        ConfigurationSection pi = m.getConfigurationSection("player-item");
        String name = pi == null ? "&e%player%" : pi.getString("name", "&e%player%");
        List<String> lore = pi == null ? new ArrayList<>() : pi.getStringList("lore");
        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < candidates.size(); i++) {
            Player o = candidates.get(start + i);
            set(menu, i, ItemUtil.head(o, Text.replace(name, "%player%", o.getName()),
                    Text.replace(lore, "%player%", o.getName())), "invite:" + o.getUniqueId());
        }
        if (candidates.isEmpty()) {
            ConfigurationSection e = m.getConfigurationSection("empty");
            if (e != null) set(menu, e.getInt("slot", 22), ItemUtil.fromConfig(e), null);
        }
        ConfigurationSection prev = m.getConfigurationSection("previous");
        ConfigurationSection next = m.getConfigurationSection("next");
        ConfigurationSection back = m.getConfigurationSection("back");
        if (page > 0 && prev != null) set(menu, prev.getInt("slot", 45), ItemUtil.fromConfig(prev), "page:" + (page - 1));
        if (page < pages - 1 && next != null) set(menu, next.getInt("slot", 53), ItemUtil.fromConfig(next), "page:" + (page + 1));
        if (back != null) set(menu, back.getInt("slot", 49), ItemUtil.fromConfig(back), "back");
        p.openInventory(menu.getInventory());
    }

    // ================================================================== ADMIN

    public void openAdmin(Player p) {
        CwMenu menu = create(CwMenu.Type.ADMIN, null, 0, title("admin.title"), 27);
        set(menu, 10, ItemUtil.simple(Material.VILLAGER_SPAWN_EGG, "&a&lNPCs", "&7Crear, eliminar y ver NPCs de duelos."), "npcs");
        set(menu, 11, ItemUtil.simple(Material.GRASS_BLOCK, "&a&lArenas", "&7Crear, configurar y activar arenas."), "arenas");
        set(menu, 12, ItemUtil.simple(Material.DIAMOND_SWORD, "&a&lKits", "&7Crear y editar los kits de duelo."), "kits");
        set(menu, 14, ItemUtil.simple(Material.CLOCK, "&e&lPartidas", "&7Duelos activos y jugadores en cola."), "duels");
        set(menu, 15, ItemUtil.simple(Material.COMPARATOR, "&e&lConfiguración", "&7Tiempos, reglas y recompensas."), "config");
        set(menu, 22, ItemUtil.simple(Material.BARRIER, "&c&lCerrar"), "close");
        p.openInventory(menu.getInventory());
    }

    public void openNpcs(Player p) {
        CwMenu menu = create(CwMenu.Type.ADMIN_NPCS, null, 0, title("admin.npcs-title"), 54);
        int slot = 0;
        for (NpcManager.Npc n : plugin.getNpcs().all()) {
            if (slot >= 45) break;
            set(menu, slot++, ItemUtil.simple(Material.ARMOR_STAND, "&e" + n.getId(),
                    "&7Nombre: &f" + n.getName(),
                    "&7Tipo: &f" + n.getType() + (n.getType().equals("PLAYER") ? " &7(skin: &f" + n.getSkin() + "&7)" : ""),
                    "&7Mundo: &f" + n.getPos().world,
                    "&7Pos: &f" + (int) n.getPos().x + " " + (int) n.getPos().y + " " + (int) n.getPos().z,
                    "", "&aClick izquierdo: &7teletransportarte",
                    "&cClick derecho: &7eliminar"), "npc:" + n.getId());
        }
        set(menu, 45, ItemUtil.simple(Material.EMERALD, "&a&lCrear NPC aquí", "&7Crea un NPC en tu ubicación."), "create");
        set(menu, 49, ItemUtil.simple(Material.ARROW, "&eVolver"), "back");
        p.openInventory(menu.getInventory());
    }

    public void openArenas(Player p) {
        CwMenu menu = create(CwMenu.Type.ADMIN_ARENAS, null, 0, title("admin.arenas-title"), 54);
        int slot = 0;
        for (Arena a : plugin.getArenas().all()) {
            if (slot >= 45) break;
            Material mat = !a.isReady() ? Material.RED_CONCRETE : (a.isEnabled() ? Material.LIME_CONCRETE : Material.YELLOW_CONCRETE);
            set(menu, slot++, ItemUtil.simple(mat, "&e" + a.getName(),
                    "&7Estado: " + (a.isEnabled() ? "&aactivada" : "&cdesactivada"),
                    "&7Configurada: " + (a.isReady() ? "&así" : "&cfalta spawn1/spawn2"),
                    "&7En uso: " + (plugin.getDuels().usesArena(a.getName()) ? "&csí" : "&ano"),
                    "", "&eClick para configurar"), "arena:" + a.getName());
        }
        set(menu, 45, ItemUtil.simple(Material.EMERALD, "&a&lCrear arena", "&7Te pedirá el nombre por chat."), "create");
        set(menu, 49, ItemUtil.simple(Material.ARROW, "&eVolver"), "back");
        p.openInventory(menu.getInventory());
    }

    public void openArena(Player p, String name) {
        Arena a = plugin.getArenas().get(name);
        if (a == null) { openArenas(p); return; }
        CwMenu menu = create(CwMenu.Type.ADMIN_ARENA, a.getName(), 0, title("admin.arena-title", "%name%", a.getName()), 27);
        set(menu, 4, ItemUtil.simple(Material.PAPER, "&e" + a.getName(),
                "&7Spawn 1: " + yn(a.getSpawn1()), "&7Spawn 2: " + yn(a.getSpawn2()),
                "&7Límites: " + (a.hasBounds() ? "&aconfigurados" : "&7sin límites"),
                "&7Salida: " + yn(a.getExit()),
                "&7Estado: " + (a.isEnabled() ? "&aactivada" : "&cdesactivada")), null);
        set(menu, 10, ItemUtil.simple(Material.LIME_BED, "&aSpawn jugador 1", "&7Usa tu posición actual."), "spawn1");
        set(menu, 11, ItemUtil.simple(Material.RED_BED, "&cSpawn jugador 2", "&7Usa tu posición actual."), "spawn2");
        set(menu, 12, ItemUtil.simple(Material.STICK, "&bLímite: esquina 1", "&7Usa tu posición actual."), "pos1");
        set(menu, 13, ItemUtil.simple(Material.BLAZE_ROD, "&bLímite: esquina 2", "&7Usa tu posición actual."), "pos2");
        set(menu, 14, ItemUtil.simple(Material.OAK_DOOR, "&6Ubicación de salida", "&7Usa tu posición actual."), "exit");
        set(menu, 16, ItemUtil.simple(a.isEnabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                a.isEnabled() ? "&aActivada &7(click para desactivar)" : "&cDesactivada &7(click para activar)"), "toggle");
        set(menu, 22, ItemUtil.simple(Material.ARROW, "&eVolver"), "back");
        set(menu, 26, ItemUtil.simple(Material.TNT, "&c&lEliminar arena", "&7Shift + click derecho para confirmar."), "delete");
        p.openInventory(menu.getInventory());
    }

    private String yn(Pos pos) {
        return pos == null ? "&cno" : "&aconfigurado";
    }

    public void openKits(Player p) {
        CwMenu menu = create(CwMenu.Type.ADMIN_KITS, null, 0, title("admin.kits-title"), 54);
        int slot = 0;
        for (Kit k : plugin.getKits().all()) {
            if (slot >= 45) break;
            set(menu, slot++, ItemUtil.simple(k.isEnabled() ? Material.DIAMOND_CHESTPLATE : Material.BARRIER, "&e" + k.getName(),
                    "&7Estado: " + (k.isEnabled() ? "&aactivo" : "&cdesactivado"),
                    "&7Efectos: &f" + k.getEffects().size(), "", "&eClick para editar"), "kit:" + k.getName());
        }
        set(menu, 45, ItemUtil.simple(Material.EMERALD, "&a&lCrear kit desde mi inventario",
                "&7Copia tu inventario actual", "&7(armadura, objetos y mano secundaria).", "&7Te pedirá el nombre por chat."), "create");
        set(menu, 49, ItemUtil.simple(Material.ARROW, "&eVolver"), "back");
        p.openInventory(menu.getInventory());
    }

    public void openKit(Player p, String name) {
        Kit k = plugin.getKits().get(name);
        if (k == null) { openKits(p); return; }
        CwMenu menu = create(CwMenu.Type.ADMIN_KIT, k.getName(), 0, title("admin.kit-title", "%name%", k.getName()), 27);
        List<String> info = new ArrayList<>();
        info.add("&7Estado: " + (k.isEnabled() ? "&aactivo" : "&cdesactivado"));
        info.add("&7Efectos:");
        if (k.getEffects().isEmpty()) info.add("&8 (ninguno)");
        for (String e : k.getEffects()) info.add("&f - " + e);
        set(menu, 4, ItemUtil.simple(Material.PAPER, "&e" + k.getName(), info), null);
        set(menu, 10, ItemUtil.simple(Material.CHEST, "&aGuardar desde mi inventario",
                "&7Reemplaza el kit con tu inventario actual."), "save");
        set(menu, 11, ItemUtil.simple(Material.ANVIL, "&bEditar (cargar a mi inventario)",
                "&7Tu inventario se respalda y se carga el kit.", "&7Luego usa &f/cwduels kit finish &7o &f/cwduels kit cancel&7."), "edit");
        set(menu, 12, ItemUtil.simple(Material.LEVER, k.isEnabled() ? "&aActivo &7(click para desactivar)" : "&cDesactivado &7(click para activar)"), "toggle");
        set(menu, 13, ItemUtil.simple(Material.POTION, "&dAñadir efecto", "&7Formato: TIPO:NIVEL:SEGUNDOS", "&7Ej: SPEED:1:-1 (-1 = infinito)"), "effect");
        set(menu, 14, ItemUtil.simple(Material.MILK_BUCKET, "&eQuitar todos los efectos"), "cleareff");
        set(menu, 22, ItemUtil.simple(Material.ARROW, "&eVolver"), "back");
        set(menu, 26, ItemUtil.simple(Material.TNT, "&c&lEliminar kit", "&7Shift + click derecho para confirmar."), "delete");
        p.openInventory(menu.getInventory());
    }

    public void openDuels(Player p) {
        CwMenu menu = create(CwMenu.Type.ADMIN_DUELS, null, 0, title("admin.duels-title"), 54);
        int slot = 0;
        for (DuelManager.Duel d : plugin.getDuels().getDuels()) {
            if (slot >= 36) break;
            set(menu, slot++, ItemUtil.simple(Material.DIAMOND_SWORD, "&e" + d.getName1() + " &7vs &e" + d.getName2(),
                    "&7Arena: &f" + d.getArenaName(), "&7Kit: &f" + d.getKit().getName(),
                    "&7Estado: &f" + d.getState().name(),
                    "&7Tiempo restante: &f" + Text.time(d.getTimeLeft()), "",
                    "&cClick derecho: &7cancelar duelo"), "duel:" + d.getArenaName());
        }
        slot = 36;
        for (UUID id : plugin.getDuels().getQueued()) {
            if (slot >= 45) break;
            Player q = Bukkit.getPlayer(id);
            if (q == null) continue;
            List<String> lore = new ArrayList<>();
            lore.add("&7En cola de búsqueda");
            lore.add("&cClick: &7sacar de la cola");
            set(menu, slot++, ItemUtil.head(q, "&e" + q.getName(), lore), "queue:" + id);
        }
        set(menu, 49, ItemUtil.simple(Material.ARROW, "&eVolver"), "back");
        p.openInventory(menu.getInventory());
    }

    public void openConfig(Player p) {
        CwMenu menu = create(CwMenu.Type.ADMIN_CONFIG, null, 0, title("admin.config-title"), 54);
        int slot = 10;
        for (Object[] n : NUMERIC) {
            String key = (String) n[0];
            int step = (Integer) n[2];
            set(menu, slot, ItemUtil.simple(Material.PAPER, "&e" + n[1],
                    "&7Valor: &f" + plugin.getConfig().getInt(key),
                    "", "&aClick izquierdo: &7+" + step, "&cClick derecho: &7-" + step, "&7Shift: &fx5"), "n:" + key);
            slot = nextSlot(slot);
        }
        slot = 19;
        for (String[] b : BOOLS) {
            boolean v = plugin.getConfig().getBoolean(b[0]);
            set(menu, slot, ItemUtil.simple(v ? Material.LIME_DYE : Material.GRAY_DYE, "&e" + b[1],
                    "&7Valor: " + (v ? "&aactivado" : "&cdesactivado"), "", "&eClick para cambiar"), "b:" + b[0]);
            slot = nextSlot(slot);
        }
        set(menu, 40, ItemUtil.simple(Material.WRITABLE_BOOK, "&bMensajes y recompensas",
                "&7Mensajes: &f/cwduels setmessage <clave> <texto>",
                "&7o edita &fmessages.yml&7 y usa &f/cwduels reload&7.",
                "&7Comandos de recompensa: &fconfig.yml &7(rewards.commands)"), null);
        set(menu, 49, ItemUtil.simple(Material.ARROW, "&eVolver"), "back");
        p.openInventory(menu.getInventory());
    }

    private int nextSlot(int slot) {
        slot++;
        if (slot % 9 == 8) slot += 2; // salta bordes
        return slot;
    }

    // ================================================================== CLICS

    public void handleClick(Player p, CwMenu menu, int slot, ClickType click) {
        String act = menu.actionAt(slot);
        if (act == null) return;
        boolean admin = menu.getType() != CwMenu.Type.MAIN && menu.getType() != CwMenu.Type.FRIENDS;
        if (admin && !p.hasPermission(ADMIN_PERM)) {
            p.closeInventory();
            plugin.send(p, "no-permission");
            return;
        }
        plugin.sound(p, "click");
        switch (menu.getType()) {
            case MAIN: clickMain(p, act); break;
            case FRIENDS: clickFriends(p, menu, act); break;
            case ADMIN: clickAdmin(p, act); break;
            case ADMIN_NPCS: clickNpcs(p, act, click); break;
            case ADMIN_ARENAS: clickArenas(p, act); break;
            case ADMIN_ARENA: clickArena(p, menu.getData(), act, click); break;
            case ADMIN_KITS: clickKits(p, act); break;
            case ADMIN_KIT: clickKit(p, menu.getData(), act, click); break;
            case ADMIN_DUELS: clickDuels(p, act, click); break;
            case ADMIN_CONFIG: clickConfig(p, act, click); break;
            default: break;
        }
    }

    private void clickMain(Player p, String act) {
        switch (act) {
            case "search":
                p.closeInventory();
                plugin.getDuels().joinQueue(p);
                break;
            case "friend":
                openFriends(p, 0);
                break;
            default:
                p.closeInventory();
                break;
        }
    }

    private void clickFriends(Player p, CwMenu menu, String act) {
        if (act.equals("back")) { openMain(p); return; }
        if (act.startsWith("page:")) {
            try { openFriends(p, Integer.parseInt(act.substring(5))); } catch (NumberFormatException ignored) { }
            return;
        }
        if (act.startsWith("invite:")) {
            Player target;
            try {
                target = Bukkit.getPlayer(UUID.fromString(act.substring(7)));
            } catch (IllegalArgumentException ex) {
                return;
            }
            p.closeInventory();
            if (target == null) { plugin.send(p, "invite.offline"); return; }
            plugin.getDuels().invite(p, target);
        }
    }

    private void clickAdmin(Player p, String act) {
        switch (act) {
            case "npcs": openNpcs(p); break;
            case "arenas": openArenas(p); break;
            case "kits": openKits(p); break;
            case "duels": openDuels(p); break;
            case "config": openConfig(p); break;
            default: p.closeInventory(); break;
        }
    }

    private void clickNpcs(Player p, String act, ClickType click) {
        if (act.equals("back")) { openAdmin(p); return; }
        if (act.equals("create")) {
            NpcManager.Npc n = plugin.getNpcs().create(p.getLocation(), null);
            plugin.send(p, "npc.created", "%id%", n.getId());
            openNpcs(p);
            return;
        }
        if (act.startsWith("npc:")) {
            String id = act.substring(4);
            NpcManager.Npc n = plugin.getNpcs().get(id);
            if (n == null) { openNpcs(p); return; }
            if (click.isRightClick()) {
                plugin.getNpcs().remove(id);
                plugin.send(p, "npc.removed", "%id%", id);
                openNpcs(p);
            } else {
                Location l = n.getPos().toLocation();
                if (l != null) p.teleport(l);
            }
        }
    }

    private void clickArenas(Player p, String act) {
        if (act.equals("back")) { openAdmin(p); return; }
        if (act.equals("create")) {
            plugin.getChatInput().prompt(p, "el nombre de la nueva arena", name -> {
                String clean = name.replace(" ", "_");
                if (plugin.getArenas().create(clean) == null) plugin.send(p, "arena.exists");
                else plugin.send(p, "arena.created", "%name%", clean);
                openArenas(p);
            });
            return;
        }
        if (act.startsWith("arena:")) openArena(p, act.substring(6));
    }

    private void clickArena(Player p, String name, String act, ClickType click) {
        Arena a = plugin.getArenas().get(name);
        if (a == null) { openArenas(p); return; }
        Pos here = Pos.of(p.getLocation());
        switch (act) {
            case "back": openArenas(p); return;
            case "spawn1": a.setSpawn1(here); plugin.send(p, "arena.spawn1-set", "%name%", a.getName()); break;
            case "spawn2": a.setSpawn2(here); plugin.send(p, "arena.spawn2-set", "%name%", a.getName()); break;
            case "pos1": a.setPos1(here); plugin.send(p, "arena.pos1-set", "%name%", a.getName()); break;
            case "pos2": a.setPos2(here); plugin.send(p, "arena.pos2-set", "%name%", a.getName()); break;
            case "exit": a.setExit(here); plugin.send(p, "arena.exit-set", "%name%", a.getName()); break;
            case "toggle":
                if (!a.isEnabled() && !a.isReady()) { plugin.send(p, "arena.not-ready"); break; }
                a.setEnabled(!a.isEnabled());
                plugin.send(p, a.isEnabled() ? "arena.enabled" : "arena.disabled", "%name%", a.getName());
                break;
            case "delete":
                if (!(click == ClickType.SHIFT_RIGHT)) return;
                if (!plugin.getArenas().delete(a.getName())) { plugin.send(p, "arena.in-use"); break; }
                plugin.send(p, "arena.deleted", "%name%", a.getName());
                openArenas(p);
                return;
            default: return;
        }
        plugin.getArenas().save();
        openArena(p, a.getName());
    }

    private void clickKits(Player p, String act) {
        if (act.equals("back")) { openAdmin(p); return; }
        if (act.equals("create")) {
            plugin.getChatInput().prompt(p, "el nombre del nuevo kit (se copiará tu inventario)", name -> {
                String clean = name.replace(" ", "_");
                if (plugin.getKits().create(clean, p) == null) plugin.send(p, "kit.exists");
                else plugin.send(p, "kit.created", "%name%", clean);
                openKits(p);
            });
            return;
        }
        if (act.startsWith("kit:")) openKit(p, act.substring(4));
    }

    private void clickKit(Player p, String name, String act, ClickType click) {
        Kit k = plugin.getKits().get(name);
        if (k == null) { openKits(p); return; }
        switch (act) {
            case "back": openKits(p); return;
            case "save":
                if (plugin.getDuels().isBusy(p.getUniqueId())) { plugin.send(p, "kit.busy"); return; }
                k.captureFrom(p);
                plugin.getKits().save();
                plugin.send(p, "kit.saved", "%name%", k.getName());
                break;
            case "edit":
                p.closeInventory();
                if (plugin.getDuels().isBusy(p.getUniqueId())) { plugin.send(p, "kit.busy"); return; }
                if (plugin.getKits().isEditing(p.getUniqueId())) { plugin.send(p, "kit.already-editing"); return; }
                if (plugin.getKits().startEdit(p, k)) plugin.send(p, "kit.editing", "%name%", k.getName());
                return;
            case "toggle":
                k.setEnabled(!k.isEnabled());
                plugin.getKits().save();
                plugin.send(p, k.isEnabled() ? "kit.toggled-on" : "kit.toggled-off", "%name%", k.getName());
                break;
            case "effect":
                plugin.getChatInput().prompt(p, "efecto TIPO:NIVEL:SEGUNDOS (ej: SPEED:1:-1)", input -> {
                    if (Kit.parseEffect(input) == null) {
                        plugin.send(p, "kit.invalid-effect");
                    } else {
                        k.getEffects().add(input.toUpperCase());
                        plugin.getKits().save();
                        plugin.send(p, "kit.effect-added");
                    }
                    openKit(p, k.getName());
                });
                return;
            case "cleareff":
                k.getEffects().clear();
                plugin.getKits().save();
                plugin.send(p, "kit.effect-cleared");
                break;
            case "delete":
                if (click != ClickType.SHIFT_RIGHT) return;
                plugin.getKits().delete(k.getName());
                plugin.send(p, "kit.deleted", "%name%", k.getName());
                openKits(p);
                return;
            default: return;
        }
        openKit(p, k.getName());
    }

    private void clickDuels(Player p, String act, ClickType click) {
        if (act.equals("back")) { openAdmin(p); return; }
        if (act.startsWith("duel:") && click.isRightClick()) {
            String arena = act.substring(5);
            for (DuelManager.Duel d : plugin.getDuels().getDuels()) {
                if (d.getArenaName().equalsIgnoreCase(arena)) {
                    plugin.getDuels().cancel(d);
                    plugin.send(p, "admin.duel-cancelled");
                    break;
                }
            }
            openDuels(p);
            return;
        }
        if (act.startsWith("queue:")) {
            try {
                UUID id = UUID.fromString(act.substring(6));
                if (plugin.getDuels().removeFromQueue(id)) {
                    Player q = Bukkit.getPlayer(id);
                    if (q != null) plugin.send(q, "queue.left");
                    plugin.send(p, "admin.queue-removed");
                }
            } catch (IllegalArgumentException ignored) { }
            openDuels(p);
        }
    }

    private void clickConfig(Player p, String act, ClickType click) {
        if (act.equals("back")) { openAdmin(p); return; }
        if (act.startsWith("b:")) {
            String key = act.substring(2);
            boolean nv = !plugin.getConfig().getBoolean(key);
            plugin.setConfigValue(key, String.valueOf(nv));
            plugin.send(p, "admin.setting-changed", "%key%", key, "%value%", String.valueOf(nv));
        } else if (act.startsWith("n:")) {
            String key = act.substring(2);
            for (Object[] n : NUMERIC) {
                if (!n[0].equals(key)) continue;
                int step = (Integer) n[2] * (click.isShiftClick() ? 5 : 1);
                int min = (Integer) n[3];
                int cur = plugin.getConfig().getInt(key);
                int nv = Math.max(min, click.isRightClick() ? cur - step : cur + step);
                plugin.setConfigValue(key, String.valueOf(nv));
                plugin.send(p, "admin.setting-changed", "%key%", key, "%value%", String.valueOf(nv));
            }
        }
        openConfig(p);
    }
}
