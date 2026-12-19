package com.craftwarmc.duels;

import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Colas, invitaciones y ciclo de vida de los duelos. */
public class DuelManager {

    public enum State { COUNTDOWN, FIGHTING, ENDING }

    public enum EndType { KILL, QUIT, FORFEIT, TIMEOUT, CANCEL, ERROR }

    public static class Duel {
        private final String arenaName;
        private final Kit kit;
        private final UUID p1, p2;
        private final String name1, name2;
        private State state = State.COUNTDOWN;
        private int countdown;
        private int timeLeft;
        private BukkitTask task;
        private final Map<Block, BlockState> webs = new LinkedHashMap<>(); // telarañas colocadas en este duelo

        Duel(String arenaName, Kit kit, Player a, Player b) {
            this.arenaName = arenaName;
            this.kit = kit;
            this.p1 = a.getUniqueId();
            this.p2 = b.getUniqueId();
            this.name1 = a.getName();
            this.name2 = b.getName();
        }

        public String getArenaName() { return arenaName; }
        public Kit getKit() { return kit; }
        public UUID getP1() { return p1; }
        public UUID getP2() { return p2; }
        public String getName1() { return name1; }
        public String getName2() { return name2; }
        public State getState() { return state; }
        public int getTimeLeft() { return timeLeft; }
        public UUID other(UUID id) { return id.equals(p1) ? p2 : p1; }
        public String nameOf(UUID id) { return id.equals(p1) ? name1 : name2; }
    }

    private static class Invite {
        final UUID from, to;
        BukkitTask expire;
        Invite(UUID from, UUID to) { this.from = from; this.to = to; }
    }

    private final CraftWarDuels plugin;
    private final Map<UUID, Duel> byPlayer = new ConcurrentHashMap<>(); // lectura también desde el hilo del chat
    private final Map<UUID, Set<UUID>> hidden = new HashMap<>(); // viewer -> jugadores que le ocultamos
    private final Set<Duel> duels = new LinkedHashSet<>();
    private final Map<UUID, Long> queue = new LinkedHashMap<>();
    private final List<UUID[]> pendingPairs = new ArrayList<>();
    private final Map<UUID, List<Invite>> invites = new HashMap<>();
    private BukkitTask ticker;
    private BukkitTask visibilityTask;
    private Team noCollide; // equipo con colisión desactivada (no se empujan, pero SÍ les pegan las flechas)
    private final Map<UUID, String> prevTeam = new HashMap<>();
    private final Set<UUID> forcing = new HashSet<>(); // jugadores a los que el plugin está teletransportando al lobby

    /** true mientras el plugin teletransporta a este jugador al lobby (para no dejar que otros plugins lo cancelen). */
    public boolean isForcingTeleport(UUID id) { return forcing.contains(id); }

    private void debug(String msg) {
        if (plugin.getConfig().getBoolean("spawn-after-duel.debug", true)) plugin.getLogger().info("[spawn-after-duel] " + msg);
    }

    public DuelManager(CraftWarDuels plugin) {
        this.plugin = plugin;
    }

    public void start() {
        if (Bukkit.getScoreboardManager() != null) {
            Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
            Team stale = sb.getTeam("cwd_nocol"); // sobrante de un apagado inesperado
            if (stale != null) stale.unregister();
            noCollide = sb.registerNewTeam("cwd_nocol");
            noCollide.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);
        }
        ticker = Bukkit.getScheduler().runTaskTimer(plugin, this::tickQueue, 20L, 20L);
        visibilityTask = Bukkit.getScheduler().runTaskTimer(plugin, this::enforceVisibility, 10L, 10L);
    }

    /** Termina todo al apagar: restaura a todos los jugadores. */
    public void shutdown() {
        if (ticker != null) ticker.cancel();
        if (visibilityTask != null) visibilityTask.cancel();
        for (Duel d : new ArrayList<>(duels)) {
            if (d.state == State.ENDING) finish(d);
            else end(d, null, EndType.CANCEL, 0);
        }
        if (noCollide != null) {
            try { noCollide.unregister(); } catch (IllegalStateException ignored) { }
            noCollide = null;
        }
        queue.clear();
        pendingPairs.clear();
        for (List<Invite> l : invites.values()) for (Invite i : l) if (i.expire != null) i.expire.cancel();
        invites.clear();
    }

    // ------------------------------------------------------------------ consultas

    public boolean isInDuel(UUID id) { return byPlayer.containsKey(id); }
    public Duel getDuel(UUID id) { return byPlayer.get(id); }
    public boolean isQueued(UUID id) { return queue.containsKey(id); }
    public List<Duel> getDuels() { return new ArrayList<>(duels); }
    public List<UUID> getQueued() { return new ArrayList<>(queue.keySet()); }

    public boolean isPending(UUID id) {
        for (UUID[] pr : pendingPairs) if (pr[0].equals(id) || pr[1].equals(id)) return true;
        return false;
    }

    /** En duelo, en cola, esperando arena o editando un kit. */
    public boolean isBusy(UUID id) {
        return byPlayer.containsKey(id) || queue.containsKey(id) || isPending(id) || plugin.getKits().isEditing(id);
    }

    // ------------------------------------------------------------------ cola

    public void joinQueue(Player p) {
        UUID id = p.getUniqueId();
        if (byPlayer.containsKey(id)) { plugin.send(p, "duel.in-duel"); return; }
        if (queue.containsKey(id) || isPending(id)) { plugin.send(p, "queue.already"); return; }
        if (plugin.getKits().isEditing(id)) { plugin.send(p, "kit.busy"); return; }
        if (plugin.getKits().pick() == null) { plugin.send(p, "duel.no-kit"); return; }
        queue.put(id, System.currentTimeMillis());
        plugin.send(p, "queue.joined");
        plugin.sound(p, "click");
        tryMatch();
    }

    /** Sale de la cola, de la espera de arena o abandona el duelo. */
    public boolean leave(Player p) {
        UUID id = p.getUniqueId();
        Duel d = byPlayer.get(id);
        if (d != null) {
            if (d.state != State.ENDING) end(d, d.other(id), EndType.FORFEIT, 0);
            return true;
        }
        if (queue.remove(id) != null) {
            plugin.send(p, "queue.left");
            return true;
        }
        Iterator<UUID[]> it = pendingPairs.iterator();
        while (it.hasNext()) {
            UUID[] pr = it.next();
            if (pr[0].equals(id) || pr[1].equals(id)) {
                it.remove();
                Player other = Bukkit.getPlayer(pr[0].equals(id) ? pr[1] : pr[0]);
                plugin.send(p, "duel.left-pending");
                if (other != null) plugin.send(other, "duel.left-pending");
                return true;
            }
        }
        plugin.send(p, "duel.not-in-queue-or-duel");
        return false;
    }

    private void tickQueue() {
        tryMatch();
        long now = System.currentTimeMillis();
        boolean noArena = arenas().findFree() == null;
        for (Map.Entry<UUID, Long> e : new ArrayList<>(queue.entrySet())) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null) { queue.remove(e.getKey()); continue; }
            if (queue.size() >= 2 && noArena) plugin.actionBar(p, plugin.msg("queue.waiting-arena"));
            else plugin.actionBar(p, plugin.msg("queue.searching", "%time%", String.valueOf((now - e.getValue()) / 1000)));
        }
        for (UUID[] pr : pendingPairs) {
            for (UUID id : pr) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) plugin.actionBar(p, plugin.msg("duel.no-arena"));
            }
        }
    }

    private ArenaManager arenas() { return plugin.getArenas(); }

    private void tryMatch() {
        // 1) duelos entre amigos esperando arena
        Iterator<UUID[]> it = pendingPairs.iterator();
        while (it.hasNext()) {
            UUID[] pr = it.next();
            Player a = Bukkit.getPlayer(pr[0]);
            Player b = Bukkit.getPlayer(pr[1]);
            if (a == null || b == null) {
                it.remove();
                Player left = a != null ? a : b;
                if (left != null) plugin.send(left, "duel.left-pending");
                continue;
            }
            Arena arena = arenas().findFree();
            if (arena == null) break;
            Kit kit = plugin.getKits().pick();
            it.remove();
            if (kit == null) {
                plugin.send(a, "duel.no-kit");
                plugin.send(b, "duel.no-kit");
                continue;
            }
            startDuel(arena, kit, a, b);
        }
        // 2) cola aleatoria
        while (queue.size() >= 2) {
            Arena arena = arenas().findFree();
            if (arena == null) break;
            Kit kit = plugin.getKits().pick();
            if (kit == null) {
                for (UUID id : new ArrayList<>(queue.keySet())) {
                    Player p = Bukkit.getPlayer(id);
                    if (p != null) plugin.send(p, "duel.no-kit");
                }
                queue.clear();
                break;
            }
            Iterator<UUID> qi = queue.keySet().iterator();
            UUID u1 = qi.next();
            UUID u2 = qi.next();
            queue.remove(u1);
            queue.remove(u2);
            Player a = Bukkit.getPlayer(u1);
            Player b = Bukkit.getPlayer(u2);
            if (a == null || b == null) {
                if (a != null) queue.put(u1, System.currentTimeMillis());
                if (b != null) queue.put(u2, System.currentTimeMillis());
                continue;
            }
            startDuel(arena, kit, a, b);
        }
    }

    // ------------------------------------------------------------------ inicio de duelo

    private void startDuel(Arena arena, Kit kit, Player a, Player b) {
        Duel d = new Duel(arena.getName(), kit, a, b);
        arena.setCurrent(d);
        duels.add(d);
        byPlayer.put(a.getUniqueId(), d);
        byPlayer.put(b.getUniqueId(), d);

        plugin.send(a, "match.found", "%player%", b.getName());
        plugin.send(b, "match.found", "%player%", a.getName());
        plugin.sound(a, "match-found");
        plugin.sound(b, "match-found");

        for (Player p : new Player[]{a, b}) {
            p.closeInventory();
            ItemStack cur = p.getItemOnCursor();
            if (!ItemUtil.isAir(cur)) {
                p.setItemOnCursor(null);
                for (ItemStack left : p.getInventory().addItem(cur).values()) {
                    p.getWorld().dropItemNaturally(p.getLocation(), left);
                }
            }
        }

        // 1) respaldo (a disco) de TODO antes de tocar nada
        boolean ok = plugin.getSnapshots().save(a);
        if (ok) {
            ok = plugin.getSnapshots().save(b);
            if (!ok) plugin.getSnapshots().discard(a.getUniqueId());
        }
        if (!ok) {
            abortBeforeTouch(d, a, b);
            return;
        }

        // 2) teletransporte
        Location l1 = arena.getSpawn1().toLocation();
        Location l2 = arena.getSpawn2().toLocation();
        boolean t1 = l1 != null && a.teleport(l1);
        boolean t2 = l2 != null && b.teleport(l2);
        if (!t1 || !t2) {
            end(d, null, EndType.ERROR, 0);
            return;
        }

        // 3) equipamiento automático completo
        kit.apply(a);
        kit.apply(b);
        for (Player p : new Player[]{a, b}) {
            if (plugin.getConfig().getBoolean("night-vision", true)) {
                PotionEffectType nv = Kit.effectType("NIGHT_VISION");
                if (nv != null) p.addPotionEffect(new PotionEffect(nv, -1, 0, false, false, true));
            }
        }
        for (Player p : new Player[]{a, b}) disableCollision(p);
        enforceVisibility();

        d.countdown = Math.max(0, plugin.getConfig().getInt("countdown-seconds", 5));
        d.timeLeft = plugin.getConfig().getInt("max-duration-seconds", 300);
        d.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> tickDuel(d), 0L, 20L);
    }

    private void abortBeforeTouch(Duel d, Player a, Player b) {
        byPlayer.remove(d.p1);
        byPlayer.remove(d.p2);
        duels.remove(d);
        arenas().release(d.arenaName);
        plugin.send(a, "duel.teleport-error");
        plugin.send(b, "duel.teleport-error");
    }

    private void tickDuel(Duel d) {
        Player a = Bukkit.getPlayer(d.p1);
        Player b = Bukkit.getPlayer(d.p2);
        if (d.state == State.COUNTDOWN) {
            if (d.countdown > 0) {
                String sec = String.valueOf(d.countdown);
                for (Player p : new Player[]{a, b}) {
                    if (p == null) continue;
                    p.sendTitle(plugin.msg("duel.countdown-title", "%seconds%", sec),
                            plugin.msg("duel.countdown-subtitle", "%seconds%", sec), 0, 25, 0);
                    plugin.sound(p, "countdown");
                }
                d.countdown--;
            } else {
                d.state = State.FIGHTING;
                for (Player p : new Player[]{a, b}) {
                    if (p == null) continue;
                    p.sendTitle(plugin.msg("duel.start-title"), plugin.msg("duel.start-subtitle"), 0, 30, 10);
                    plugin.sound(p, "start");
                }
            }
        } else if (d.state == State.FIGHTING) {
            int max = plugin.getConfig().getInt("max-duration-seconds", 300);
            if (max > 0) {
                d.timeLeft--;
                for (Player p : new Player[]{a, b}) {
                    if (p != null) plugin.actionBar(p, plugin.msg("duel.actionbar", "%time%", Text.time(d.timeLeft)));
                }
                if (d.timeLeft <= 0) end(d, null, EndType.TIMEOUT, endDelay());
            }
        }
    }

    private int endDelay() {
        return Math.max(0, plugin.getConfig().getInt("end-delay-seconds", 3)) * 20;
    }

    // ------------------------------------------------------------------ fin de duelo

    /** El jugador perdió (vida letal interceptada o muerte real). */
    public void handleLoser(Player loser, boolean immediate) {
        Duel d = byPlayer.get(loser.getUniqueId());
        if (d == null || d.state == State.ENDING) return;
        end(d, d.other(loser.getUniqueId()), EndType.KILL, immediate ? 0 : endDelay());
    }

    /** Muerte real dentro del duelo: se procesa en el siguiente tick para poder reaparecer al jugador. */
    public void handleRealDeath(Player dead) {
        UUID id = dead.getUniqueId();
        Duel d = byPlayer.get(id);
        if (d == null || d.state == State.ENDING) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (d.state != State.ENDING) end(d, d.other(id), EndType.KILL, 0);
        });
    }

    public void cancel(Duel d) {
        if (d.state != State.ENDING) end(d, null, EndType.CANCEL, 0);
    }

    public void end(Duel d, UUID winner, EndType type, int delayTicks) {
        if (d.state == State.ENDING) return;
        d.state = State.ENDING;
        if (d.task != null) d.task.cancel();

        Player pw = winner == null ? null : Bukkit.getPlayer(winner);
        UUID loserId = winner == null ? null : d.other(winner);
        Player pl = loserId == null ? null : Bukkit.getPlayer(loserId);

        // al terminar (gane quien gane) se les quita de inmediato el estado de combate/PvP
        for (UUID id : new UUID[]{d.p1, d.p2}) {
            Player pp = Bukkit.getPlayer(id);
            if (pp != null) untag(pp);
        }

        switch (type) {
            case KILL:
                if (pw != null) win(pw, d.nameOf(loserId));
                if (pl != null) lose(pl, d.nameOf(winner));
                break;
            case QUIT:
                if (pw != null) {
                    plugin.send(pw, "duel.opponent-left");
                    win(pw, d.nameOf(loserId));
                }
                break;
            case FORFEIT:
                if (pl != null) plugin.send(pl, "duel.forfeit");
                if (pw != null) {
                    plugin.send(pw, "duel.opponent-left");
                    win(pw, d.nameOf(loserId));
                }
                break;
            case TIMEOUT:
                for (UUID id : new UUID[]{d.p1, d.p2}) {
                    Player p = Bukkit.getPlayer(id);
                    if (p == null) continue;
                    plugin.send(p, "duel.timeout");
                    plugin.send(p, "duel.draw");
                    p.sendTitle(plugin.msg("duel.draw-title"), "", 5, 40, 10);
                }
                break;
            case CANCEL:
                for (UUID id : new UUID[]{d.p1, d.p2}) {
                    Player p = Bukkit.getPlayer(id);
                    if (p != null) plugin.send(p, "duel.cancelled");
                }
                break;
            case ERROR:
                for (UUID id : new UUID[]{d.p1, d.p2}) {
                    Player p = Bukkit.getPlayer(id);
                    if (p != null) plugin.send(p, "duel.teleport-error");
                }
                break;
            default:
                break;
        }

        if (pw != null && (type == EndType.KILL || type == EndType.QUIT || type == EndType.FORFEIT)) {
            giveRewards(pw);
        }

        if (delayTicks <= 0 || !plugin.isEnabled()) finish(d);
        else Bukkit.getScheduler().runTaskLater(plugin, () -> finish(d), delayTicks);
    }

    private void win(Player p, String opponent) {
        plugin.send(p, "duel.win", "%player%", opponent);
        p.sendTitle(plugin.msg("duel.win-title"), "", 5, 40, 10);
        plugin.sound(p, "win");
    }

    private void lose(Player p, String opponent) {
        plugin.send(p, "duel.lose", "%player%", opponent);
        p.sendTitle(plugin.msg("duel.lose-title"), "", 5, 40, 10);
        plugin.sound(p, "lose");
    }

    private void giveRewards(Player winner) {
        if (!plugin.getConfig().getBoolean("rewards.enabled", false)) return;
        for (String cmd : plugin.getConfig().getStringList("rewards.commands")) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("%player%", winner.getName()));
        }
    }

    /** Limpia la sesión y RESTAURA a cada jugador (inventario, armadura, XP, efectos, salud, ubicación...). */
    private void finish(Duel d) {
        clearWebs(d);
        Arena arena = arenas().get(d.arenaName);
        Location exit = null;
        if (arena != null && arena.getExit() != null && plugin.getConfig().getBoolean("use-exit-location", false)) {
            exit = arena.getExit().toLocation();
        }
        for (UUID id : new UUID[]{d.p1, d.p2}) {
            if (byPlayer.get(id) != d) continue;
            byPlayer.remove(id);
            unhide(id);
            restoreCollision(id, d.nameOf(id));
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                // un fallo con un jugador nunca debe dejar al otro atrapado en la arena
                try {
                    restore(p, exit, 0, true);
                } catch (Throwable ex) {
                    plugin.getLogger().warning("Error al restaurar a " + p.getName() + ": " + ex);
                }
            }
            // si está desconectado, el respaldo en disco se restaura al volver a entrar
        }
        duels.remove(d);
        arenas().release(d.arenaName);
    }

    private void restore(Player p, Location exit, int tries, boolean toSpawn) {
        if (p.isDead()) {
            if (!plugin.isEnabled() || tries > 5) return; // se recuperará al volver a entrar
            p.spigot().respawn();
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline()) restore(p, exit, tries + 1, toSpawn);
            }, 2L);
            return;
        }
        boolean restored = plugin.getSnapshots().restore(p, exit);
        if (restored && toSpawn) sendToSpawn(p);
    }

    /** Después del duelo manda al jugador al spawn ejecutando /spawn (configurable en config.yml). */
    private void sendToSpawn(Player p) {
        if (!plugin.getConfig().getBoolean("spawn-after-duel.enabled", true)) return;
        long delay = Math.max(1, plugin.getConfig().getInt("spawn-after-duel.delay-ticks", 5));
        if (!plugin.isEnabled()) { runSpawn(p); return; }
        // un poco después, ya fuera del cierre del duelo y con el jugador totalmente restaurado
        Bukkit.getScheduler().runTaskLater(plugin, () -> runSpawn(p), delay);
    }

    private void runSpawn(Player p) {
        try {
            if (!p.isOnline() || byPlayer.containsKey(p.getUniqueId())) return; // ya entró a otro duelo
            // 1) quitar el estado de combate/PvP otra vez, por si algo lo volvió a activar
            untag(p);
            // 2) si hay lobby configurado (/cwduels setlobby) se teletransporta directo, sin depender de /spawn
            Location lobby = getLobby();
            if (lobby != null) {
                p.setFallDistance(0f);
                boolean tp;
                forcing.add(p.getUniqueId());
                try {
                    tp = p.teleport(lobby);
                } finally {
                    forcing.remove(p.getUniqueId());
                }
                debug("lobby de " + p.getName() + " -> " + (tp ? "teletransportado" : "BLOQUEADO por otro plugin"));
                return;
            }
            debug("no hay lobby guardado (usa /cwduels setlobby); se usará el comando para " + p.getName());
            // 3) si no, se ejecuta el comando (por defecto /spawn)
            String cmd = plugin.getConfig().getString("spawn-after-duel.command", "spawn");
            if (cmd == null) return;
            cmd = cmd.trim();
            if (cmd.startsWith("/")) cmd = cmd.substring(1);
            if (cmd.isEmpty()) return;
            cmd = cmd.replace("%player%", p.getName());
            boolean console = "console".equalsIgnoreCase(plugin.getConfig().getString("spawn-after-duel.run-as", "player"));
            if (console) Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
            else p.performCommand(cmd);
        } catch (Throwable ex) {
            plugin.getLogger().warning("No se pudo enviar a " + p.getName() + " al spawn: " + ex);
        }
    }

    /** Ejecuta (desde consola) los comandos configurados para quitar el estado de combate/PvP al jugador. */
    private void untag(Player p) {
        untagPvPManager(p);
        for (String pre : plugin.getConfig().getStringList("spawn-after-duel.untag-commands")) {
            if (pre == null) continue;
            pre = pre.trim();
            if (pre.startsWith("/")) pre = pre.substring(1);
            if (pre.isEmpty()) continue;
            try {
                boolean ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), pre.replace("%player%", p.getName()));
                debug("untag '" + pre.replace("%player%", p.getName()) + "' -> " + (ok ? "ejecutado" : "NO existe o falló (cambia este comando en config.yml)"));
            } catch (Throwable ex) {
                plugin.getLogger().warning("Falló el comando para quitar PvP '" + pre + "': " + ex);
            }
        }
    }

    /** Quita el tag de combate de PvPManager (sin dependencia directa: se usa por reflexión). */
    private void untagPvPManager(Player p) {
        Plugin pm = Bukkit.getPluginManager().getPlugin("PvPManager");
        if (pm == null || !pm.isEnabled()) return;
        try {
            Object handler = pm.getClass().getMethod("getPlayerHandler").invoke(pm);
            Object pvp = null;
            for (Method m : handler.getClass().getMethods()) {
                if (m.getName().equals("get") && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].isAssignableFrom(Player.class)) {
                    pvp = m.invoke(handler, p);
                    break;
                }
            }
            if (pvp == null) { debug("PvPManager: no se encontró al jugador " + p.getName()); return; }
            Method un = null;
            for (Method m : pvp.getClass().getMethods()) {
                if (m.getParameterCount() == 0 && m.getName().equalsIgnoreCase("untag")) { un = m; break; }
            }
            if (un == null) { debug("PvPManager: esta versión no tiene untag()"); return; }
            un.invoke(pvp);
            debug("PvPManager: tag de combate quitado a " + p.getName());
        } catch (Throwable ex) {
            debug("PvPManager: no se pudo quitar el tag a " + p.getName() + " -> " + ex);
        }
    }

    private File lobbyFile() { return new File(plugin.getDataFolder(), "lobby.yml"); }

    /** Lobby/spawn guardado con /cwduels setlobby (null si no hay). */
    public Location getLobby() {
        File f = lobbyFile();
        if (!f.exists()) return null;
        Pos pos = Pos.read(YamlConfiguration.loadConfiguration(f), "lobby");
        return pos == null ? null : pos.toLocation();
    }

    public boolean setLobby(Location l) {
        YamlConfiguration y = new YamlConfiguration();
        Pos.of(l).write(y, "lobby");
        try {
            y.save(lobbyFile());
            return true;
        } catch (IOException ex) {
            plugin.getLogger().warning("No se pudo guardar lobby.yml: " + ex.getMessage());
            return false;
        }
    }

    // ------------------------------------------------------------------ una sola arena compartida

    // ------------------------------------------------------------------ telarañas (se borran al terminar el duelo)

    /** Registra una telaraña colocada. false si se alcanzó el límite. */
    public boolean addWeb(Duel d, BlockState replaced, Block placed) {
        int max = plugin.getConfig().getInt("rules.max-cobwebs", 100);
        if (max > 0 && d.webs.size() >= max) return false;
        d.webs.put(placed, replaced);
        return true;
    }

    public boolean hasWeb(Duel d, Block b) {
        return d.webs.containsKey(b);
    }

    /** Quita todas las telarañas del duelo y devuelve el bloque que había antes. */
    private void clearWebs(Duel d) {
        for (Map.Entry<Block, BlockState> en : d.webs.entrySet()) {
            if (en.getKey().getType() == Material.COBWEB) en.getValue().update(true, false);
        }
        d.webs.clear();
    }

    /** true si algún duelo activo usa esa arena. */
    public boolean usesArena(String name) {
        for (Duel d : duels) if (d.arenaName.equalsIgnoreCase(name)) return true;
        return false;
    }

    /**
     * Cada duelista solo ve a su rival: oculta a todos los demás (otros duelos incluidos).
     * Se ejecuta al empezar un duelo y se repite cada medio segundo por si entra alguien o
     * otro plugin vuelve a mostrar a un jugador.
     */
    private void enforceVisibility() {
        if (byPlayer.isEmpty()) return;
        for (Map.Entry<UUID, Duel> en : new ArrayList<>(byPlayer.entrySet())) {
            Player f = Bukkit.getPlayer(en.getKey());
            if (f == null) continue;
            Duel fd = en.getValue();
            for (Player o : Bukkit.getOnlinePlayers()) {
                if (o.getUniqueId().equals(f.getUniqueId())) continue;
                if (byPlayer.get(o.getUniqueId()) == fd) continue; // su rival
                if (!f.canSee(o)) continue;
                f.hidePlayer(plugin, o);
                hidden.computeIfAbsent(f.getUniqueId(), k -> new HashSet<>()).add(o.getUniqueId());
            }
        }
    }

    /** Evita empujones usando la regla de colisión de equipos (no toca el "collides" del jugador, así las flechas pegan). */
    private void disableCollision(Player p) {
        if (noCollide == null || Bukkit.getScoreboardManager() == null) return;
        Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
        Team prev = sb.getEntryTeam(p.getName());
        if (prev != null && !prev.getName().equals(noCollide.getName())) prevTeam.put(p.getUniqueId(), prev.getName());
        noCollide.addEntry(p.getName());
    }

    private void restoreCollision(UUID id, String name) {
        if (noCollide != null) noCollide.removeEntry(name);
        String pt = prevTeam.remove(id);
        if (pt != null && Bukkit.getScoreboardManager() != null) {
            Team t = Bukkit.getScoreboardManager().getMainScoreboard().getTeam(pt);
            if (t != null) t.addEntry(name);
        }
    }

    /** Vuelve a mostrar a este jugador (solo lo que nosotros ocultamos). */
    private void unhide(UUID id) {
        Player p = Bukkit.getPlayer(id);
        Set<UUID> mine = hidden.remove(id);
        if (mine != null && p != null) {
            for (UUID t : mine) {
                Player tp = Bukkit.getPlayer(t);
                if (tp != null) p.showPlayer(plugin, tp);
            }
        }
        for (Map.Entry<UUID, Set<UUID>> en : new ArrayList<>(hidden.entrySet())) {
            if (en.getValue().remove(id)) {
                Player viewer = Bukkit.getPlayer(en.getKey());
                if (viewer != null && p != null) viewer.showPlayer(plugin, p);
            }
        }
    }

    // ------------------------------------------------------------------ desconexión

    public void handleQuit(Player p) {
        UUID id = p.getUniqueId();
        queue.remove(id);

        Iterator<UUID[]> it = pendingPairs.iterator();
        while (it.hasNext()) {
            UUID[] pr = it.next();
            if (pr[0].equals(id) || pr[1].equals(id)) {
                it.remove();
                Player other = Bukkit.getPlayer(pr[0].equals(id) ? pr[1] : pr[0]);
                if (other != null) plugin.send(other, "duel.left-pending");
            }
        }
        removeInvitesOf(id);

        Duel d = byPlayer.get(id);
        if (d != null) {
            if (d.state != State.ENDING) {
                end(d, d.other(id), EndType.QUIT, 0); // finish() también restaura a quien se desconecta
            } else if (byPlayer.remove(id, d)) {
                unhide(id);
                restoreCollision(id, p.getName());
                restore(p, null, 0, false); // se está desconectando: no tiene sentido mandarlo al spawn
            }
        }
        if (plugin.getKits().isEditing(id)) plugin.getKits().cancelEdit(p);
    }

    // ------------------------------------------------------------------ invitaciones

    public void invite(Player from, Player to) {
        if (from.getUniqueId().equals(to.getUniqueId())) { plugin.send(from, "invite.self"); return; }
        if (isBusy(from.getUniqueId())) { plugin.send(from, "invite.busy-self"); return; }
        if (isBusy(to.getUniqueId())) { plugin.send(from, "invite.busy-target", "%player%", to.getName()); return; }
        List<Invite> list = invites.computeIfAbsent(to.getUniqueId(), k -> new ArrayList<>());
        for (Invite i : list) {
            if (i.from.equals(from.getUniqueId())) { plugin.send(from, "invite.already-sent"); return; }
        }
        int secs = Math.max(5, plugin.getConfig().getInt("invite-expire-seconds", 30));
        Invite inv = new Invite(from.getUniqueId(), to.getUniqueId());
        inv.expire = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!removeInvite(inv)) return;
            Player f = Bukkit.getPlayer(inv.from);
            Player t = Bukkit.getPlayer(inv.to);
            if (f != null) plugin.send(f, "invite.expired-sender", "%player%", t != null ? t.getName() : "?");
            if (t != null) plugin.send(t, "invite.expired-target", "%player%", f != null ? f.getName() : "?");
        }, secs * 20L);
        list.add(inv);

        plugin.send(from, "invite.sent", "%player%", to.getName(), "%seconds%", String.valueOf(secs));
        plugin.sound(to, "invite");

        TextComponent line = new TextComponent(TextComponent.fromLegacyText(
                plugin.prefixed("invite.received", "%player%", from.getName(), "%seconds%", String.valueOf(secs))));
        TextComponent accept = new TextComponent(TextComponent.fromLegacyText(plugin.msg("invite.accept-button")));
        accept.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/cwduels accept " + from.getName()));
        TextComponent deny = new TextComponent(TextComponent.fromLegacyText(plugin.msg("invite.deny-button")));
        deny.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/cwduels deny " + from.getName()));
        to.spigot().sendMessage(line, new TextComponent(" "), accept, new TextComponent(" "), deny);
    }

    private Invite findInvite(Player target, String fromName) {
        List<Invite> list = invites.get(target.getUniqueId());
        if (list == null || list.isEmpty()) return null;
        if (fromName == null) return list.get(list.size() - 1);
        for (Invite i : list) {
            Player f = Bukkit.getPlayer(i.from);
            if (f != null && f.getName().equalsIgnoreCase(fromName)) return i;
        }
        return null;
    }

    private boolean removeInvite(Invite inv) {
        if (inv.expire != null) inv.expire.cancel();
        List<Invite> list = invites.get(inv.to);
        boolean removed = list != null && list.remove(inv);
        if (list != null && list.isEmpty()) invites.remove(inv.to);
        return removed;
    }

    private void removeInvitesOf(UUID id) {
        List<Invite> toRemove = new ArrayList<>();
        for (List<Invite> l : invites.values()) {
            for (Invite i : l) if (i.from.equals(id) || i.to.equals(id)) toRemove.add(i);
        }
        for (Invite i : toRemove) removeInvite(i);
    }

    public void accept(Player target, String fromName) {
        Invite inv = findInvite(target, fromName);
        if (inv == null) {
            plugin.send(target, fromName == null ? "invite.none" : "invite.not-found");
            return;
        }
        removeInvite(inv);
        Player from = Bukkit.getPlayer(inv.from);
        if (from == null) { plugin.send(target, "invite.sender-unavailable"); return; }
        if (isBusy(from.getUniqueId())) { plugin.send(target, "invite.busy-target", "%player%", from.getName()); return; }
        if (isBusy(target.getUniqueId())) { plugin.send(target, "duel.in-duel"); return; }
        if (plugin.getKits().pick() == null) {
            plugin.send(target, "duel.no-kit");
            plugin.send(from, "duel.no-kit");
            return;
        }
        removeInvitesOf(from.getUniqueId());
        removeInvitesOf(target.getUniqueId());
        plugin.send(from, "invite.accepted", "%player%", target.getName());
        pendingPairs.add(new UUID[]{from.getUniqueId(), target.getUniqueId()});
        tryMatch();
        if (isPending(target.getUniqueId())) {
            plugin.send(from, "duel.no-arena");
            plugin.send(target, "duel.no-arena");
        }
    }

    public void deny(Player target, String fromName) {
        Invite inv = findInvite(target, fromName);
        if (inv == null) {
            plugin.send(target, fromName == null ? "invite.none" : "invite.not-found");
            return;
        }
        removeInvite(inv);
        Player from = Bukkit.getPlayer(inv.from);
        plugin.send(target, "invite.denied-self", "%player%", from != null ? from.getName() : "?");
        if (from != null) plugin.send(from, "invite.denied", "%player%", target.getName());
    }

    // ------------------------------------------------------------------ admin

    public boolean removeFromQueue(UUID id) {
        return queue.remove(id) != null;
    }
}
