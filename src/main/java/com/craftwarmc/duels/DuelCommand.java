package com.craftwarmc.duels;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class DuelCommand implements CommandExecutor, TabCompleter {
    private static final String ADMIN = "craftwarduels.admin";
    private static final String USE = "craftwarduels.use";
    private final CraftWarDuels plugin;

    public DuelCommand(CraftWarDuels plugin) {
        this.plugin = plugin;
    }

    private Player player(CommandSender s) {
        if (s instanceof Player) return (Player) s;
        plugin.send(s, "players-only");
        return null;
    }

    private boolean admin(CommandSender s) {
        if (s.hasPermission(ADMIN)) return true;
        plugin.send(s, "no-permission");
        return false;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            Player p = player(sender);
            if (p == null) return true;
            if (!p.hasPermission(USE)) { plugin.send(p, "no-permission"); return true; }
            if (plugin.getDuels().isInDuel(p.getUniqueId())) { plugin.send(p, "duel.in-duel"); return true; }
            plugin.getMenuManager().openMain(p);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help":
                plugin.send(sender, "usage.main");
                return true;
            case "leave": {
                Player p = player(sender);
                if (p != null) plugin.getDuels().leave(p);
                return true;
            }
            case "accept":
            case "deny":
            case "decline": {
                Player p = player(sender);
                if (p == null) return true;
                if (!p.hasPermission(USE)) { plugin.send(p, "no-permission"); return true; }
                String from = args.length > 1 ? args[1] : null;
                if (sub.equals("accept")) plugin.getDuels().accept(p, from);
                else plugin.getDuels().deny(p, from);
                return true;
            }
            case "duel": {
                Player p = player(sender);
                if (p == null) return true;
                if (!p.hasPermission(USE)) { plugin.send(p, "no-permission"); return true; }
                if (args.length < 2) { plugin.send(p, "usage.main"); return true; }
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t == null) { plugin.send(p, "invite.offline"); return true; }
                plugin.getDuels().invite(p, t);
                return true;
            }
            case "admin": {
                Player p = player(sender);
                if (p == null || !admin(p)) return true;
                plugin.getMenuManager().openAdmin(p);
                return true;
            }
            case "reload":
                if (!admin(sender)) return true;
                plugin.reloadAll();
                plugin.send(sender, "reloaded");
                return true;
            case "setlobby": {
                if (!admin(sender)) return true;
                Player lp = player(sender);
                if (lp == null) return true;
                boolean saved = plugin.getDuels().setLobby(lp.getLocation());
                lp.sendMessage(Text.color(saved
                        ? "&aLobby guardado. Al terminar cada duelo los 2 jugadores serán llevados aquí."
                        : "&cNo se pudo guardar el lobby (revisa la consola)."));
                return true;
            }
            case "setmessage":
                if (!admin(sender)) return true;
                if (args.length < 3) { plugin.send(sender, "usage.main"); return true; }
                plugin.send(sender, plugin.setMessage(args[1], String.join(" ", Arrays.copyOfRange(args, 2, args.length)))
                        ? "admin.message-set" : "admin.message-missing");
                return true;
            case "npc":
                if (!admin(sender)) return true;
                npc(sender, args);
                return true;
            case "arena":
                if (!admin(sender)) return true;
                arena(sender, args);
                return true;
            case "kit":
                if (!admin(sender)) return true;
                kit(sender, args);
                return true;
            default:
                plugin.send(sender, "unknown-command");
                return true;
        }
    }

    // ------------------------------------------------------------------ npc

    private void npc(CommandSender s, String[] a) {
        if (a.length < 2) { plugin.send(s, "usage.main"); return; }
        NpcManager nm = plugin.getNpcs();
        switch (a[1].toLowerCase(Locale.ROOT)) {
            case "create": {
                Player p = player(s);
                if (p == null) return;
                String name = a.length > 2 ? String.join(" ", Arrays.copyOfRange(a, 2, a.length)) : null;
                NpcManager.Npc n = nm.create(p.getLocation(), name);
                plugin.send(s, "npc.created", "%id%", n.getId());
                break;
            }
            case "remove": {
                String id = null;
                if (a.length > 2) {
                    id = a[2];
                } else {
                    Player p = player(s);
                    if (p == null) return;
                    NpcManager.Npc near = nm.nearest(p.getLocation(), 5);
                    if (near == null) { plugin.send(s, "npc.none-near"); return; }
                    id = near.getId();
                }
                if (nm.remove(id)) plugin.send(s, "npc.removed", "%id%", id);
                else plugin.send(s, "npc.not-found");
                break;
            }
            case "list":
                plugin.send(s, "npc.list-header");
                for (NpcManager.Npc n : nm.all()) {
                    s.sendMessage(plugin.msg("npc.list-line", "%id%", n.getId(), "%world%", n.getPos().world,
                            "%x%", String.valueOf((int) n.getPos().x), "%y%", String.valueOf((int) n.getPos().y),
                            "%z%", String.valueOf((int) n.getPos().z), "%name%", n.getName()));
                }
                break;
            case "setname":
            case "setskin":
            case "settype": {
                if (a.length < 4) { plugin.send(s, "usage.main"); return; }
                NpcManager.Npc n = nm.get(a[2]);
                if (n == null) { plugin.send(s, "npc.not-found"); return; }
                String value = String.join(" ", Arrays.copyOfRange(a, 3, a.length));
                String sub = a[1].toLowerCase(Locale.ROOT);
                if (sub.equals("setname")) {
                    nm.setName(n, value);
                    plugin.send(s, "npc.renamed");
                } else if (sub.equals("setskin")) {
                    nm.setSkin(n, a[3]);
                    plugin.send(s, "npc.skin-set");
                } else if (nm.setType(n, a[3])) {
                    plugin.send(s, "npc.type-set");
                } else {
                    plugin.send(s, "npc.invalid-type");
                }
                break;
            }
            default:
                plugin.send(s, "usage.main");
        }
    }

    // ------------------------------------------------------------------ arena

    private void arena(CommandSender s, String[] a) {
        if (a.length < 2) { plugin.send(s, "usage.main"); return; }
        ArenaManager am = plugin.getArenas();
        String sub = a[1].toLowerCase(Locale.ROOT);
        if (sub.equals("list")) {
            plugin.send(s, "arena.list-header");
            for (Arena ar : am.all()) {
                String state = !ar.isReady() ? "&c(incompleta)" : (ar.isEnabled() ? "&a(activa)" : "&e(desactivada)")
                        + (plugin.getDuels().usesArena(ar.getName()) ? " &c[en uso]" : "");
                s.sendMessage(plugin.msg("arena.list-line", "%name%", ar.getName(), "%state%", state));
            }
            return;
        }
        if (a.length < 3) { plugin.send(s, "usage.main"); return; }
        String name = a[2];
        if (sub.equals("create")) {
            if (am.create(name) == null) plugin.send(s, "arena.exists");
            else plugin.send(s, "arena.created", "%name%", name);
            return;
        }
        Arena ar = am.get(name);
        if (ar == null) { plugin.send(s, "arena.not-found"); return; }
        switch (sub) {
            case "delete":
                if (am.delete(name)) plugin.send(s, "arena.deleted", "%name%", ar.getName());
                else plugin.send(s, "arena.in-use");
                return;
            case "enable":
                if (!ar.isReady()) { plugin.send(s, "arena.not-ready"); return; }
                ar.setEnabled(true);
                am.save();
                plugin.send(s, "arena.enabled", "%name%", ar.getName());
                return;
            case "disable":
                ar.setEnabled(false);
                am.save();
                plugin.send(s, "arena.disabled", "%name%", ar.getName());
                return;
            case "setspawn1":
            case "setspawn2":
            case "setpos1":
            case "setpos2":
            case "setexit": {
                Player p = player(s);
                if (p == null) return;
                Pos here = Pos.of(p.getLocation());
                String key;
                if (sub.equals("setspawn1")) { ar.setSpawn1(here); key = "arena.spawn1-set"; }
                else if (sub.equals("setspawn2")) { ar.setSpawn2(here); key = "arena.spawn2-set"; }
                else if (sub.equals("setpos1")) { ar.setPos1(here); key = "arena.pos1-set"; }
                else if (sub.equals("setpos2")) { ar.setPos2(here); key = "arena.pos2-set"; }
                else { ar.setExit(here); key = "arena.exit-set"; }
                am.save();
                plugin.send(s, key, "%name%", ar.getName());
                return;
            }
            default:
                plugin.send(s, "usage.main");
        }
    }

    // ------------------------------------------------------------------ kit

    private void kit(CommandSender s, String[] a) {
        Player p = player(s);
        if (p == null) return;
        KitManager km = plugin.getKits();
        if (a.length < 2) {
            plugin.getMenuManager().openKits(p);
            return;
        }
        String sub = a[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "list":
                plugin.send(s, "kit.list-header");
                for (Kit k : km.all()) {
                    s.sendMessage(plugin.msg("kit.list-line", "%name%", k.getName(),
                            "%state%", k.isEnabled() ? "&a(activo)" : "&c(desactivado)"));
                }
                return;
            case "finish":
                String editing = km.editingKit(p.getUniqueId());
                if (km.finishEdit(p)) plugin.send(s, "kit.finished", "%name%", editing);
                else plugin.send(s, "kit.not-editing");
                return;
            case "cancel":
                if (km.cancelEdit(p)) plugin.send(s, "kit.cancelled");
                else plugin.send(s, "kit.not-editing");
                return;
            default:
                break;
        }
        if (a.length < 3) { plugin.send(s, "usage.main"); return; }
        String name = a[2];
        boolean busy = plugin.getDuels().isBusy(p.getUniqueId());
        switch (sub) {
            case "create":
                if (busy) { plugin.send(s, "kit.busy"); return; }
                if (km.create(name, p) == null) plugin.send(s, "kit.exists");
                else plugin.send(s, "kit.created", "%name%", name);
                return;
            case "delete":
                if (km.delete(name)) plugin.send(s, "kit.deleted", "%name%", name);
                else plugin.send(s, "kit.not-found");
                return;
            default:
                break;
        }
        Kit k = km.get(name);
        if (k == null) { plugin.send(s, "kit.not-found"); return; }
        switch (sub) {
            case "save":
                if (busy) { plugin.send(s, "kit.busy"); return; }
                k.captureFrom(p);
                km.save();
                plugin.send(s, "kit.saved", "%name%", k.getName());
                return;
            case "edit":
                if (km.isEditing(p.getUniqueId())) { plugin.send(s, "kit.already-editing"); return; }
                if (busy) { plugin.send(s, "kit.busy"); return; }
                if (km.startEdit(p, k)) plugin.send(s, "kit.editing", "%name%", k.getName());
                return;
            case "toggle":
                k.setEnabled(!k.isEnabled());
                km.save();
                plugin.send(s, k.isEnabled() ? "kit.toggled-on" : "kit.toggled-off", "%name%", k.getName());
                return;
            case "effect":
                if (a.length >= 4 && a[3].equalsIgnoreCase("clear")) {
                    k.getEffects().clear();
                    km.save();
                    plugin.send(s, "kit.effect-cleared");
                } else if (a.length >= 5 && a[3].equalsIgnoreCase("add") && Kit.parseEffect(a[4]) != null) {
                    k.getEffects().add(a[4].toUpperCase(Locale.ROOT));
                    km.save();
                    plugin.send(s, "kit.effect-added");
                } else {
                    plugin.send(s, "kit.invalid-effect");
                }
                return;
            default:
                plugin.send(s, "usage.main");
        }
    }

    // ------------------------------------------------------------------ tab

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] a) {
        List<String> out = new ArrayList<>();
        boolean adm = sender.hasPermission(ADMIN);
        if (a.length == 1) {
            out.addAll(Arrays.asList("help", "leave", "accept", "deny", "duel"));
            if (adm) out.addAll(Arrays.asList("admin", "npc", "arena", "kit", "reload", "setmessage", "setlobby"));
        } else if (a.length == 2) {
            switch (a[0].toLowerCase(Locale.ROOT)) {
                case "accept":
                case "deny":
                case "duel":
                    for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
                    break;
                case "npc":
                    if (adm) out.addAll(Arrays.asList("create", "remove", "list", "setname", "setskin", "settype"));
                    break;
                case "arena":
                    if (adm) out.addAll(Arrays.asList("create", "delete", "setspawn1", "setspawn2", "setpos1", "setpos2",
                            "setexit", "enable", "disable", "list"));
                    break;
                case "kit":
                    if (adm) out.addAll(Arrays.asList("create", "save", "edit", "finish", "cancel", "delete", "toggle", "list", "effect"));
                    break;
                default:
                    break;
            }
        } else if (a.length == 3 && adm) {
            String root = a[0].toLowerCase(Locale.ROOT);
            if (root.equals("arena") && !a[1].equalsIgnoreCase("create") && !a[1].equalsIgnoreCase("list")) {
                for (Arena ar : plugin.getArenas().all()) out.add(ar.getName());
            } else if (root.equals("kit") && !a[1].equalsIgnoreCase("create")) {
                for (Kit k : plugin.getKits().all()) out.add(k.getName());
            } else if (root.equals("npc") && !a[1].equalsIgnoreCase("create")) {
                for (NpcManager.Npc n : plugin.getNpcs().all()) out.add(n.getId());
            }
        } else if (a.length == 4 && adm && a[0].equalsIgnoreCase("kit") && a[1].equalsIgnoreCase("effect")) {
            out.addAll(Arrays.asList("add", "clear"));
        }
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
}
