package com.craftwarmc.duels;

import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Guarda y restaura el estado original de los jugadores.
 * Cada snapshot se escribe a disco (plugins/CraftWarDuels/recovery/UUID.yml) ANTES de tocar al jugador,
 * así que si el servidor se apaga o crashea, el jugador recupera todo al volver a entrar.
 */
public class SnapshotManager {
    private final CraftWarDuels plugin;
    private final File dir;
    private final Map<UUID, PlayerSnapshot> active = new HashMap<>();

    public SnapshotManager(CraftWarDuels plugin) {
        this.plugin = plugin;
        this.dir = new File(plugin.getDataFolder(), "recovery");
        if (!dir.exists() && !dir.mkdirs()) plugin.getLogger().warning("No se pudo crear la carpeta recovery.");
    }

    private File file(UUID id) {
        return new File(dir, id + ".yml");
    }

    public boolean has(UUID id) {
        return active.containsKey(id) || file(id).exists();
    }

    /** Guarda el estado actual del jugador (memoria + disco). Devuelve false si no se pudo escribir a disco. */
    public boolean save(Player p) {
        PlayerSnapshot snap = PlayerSnapshot.capture(p);
        File target = file(p.getUniqueId());
        File tmp = new File(dir, p.getUniqueId() + ".tmp");
        try {
            snap.toYaml().save(tmp);
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            plugin.getLogger().severe("No se pudo guardar el respaldo de " + p.getName() + ": " + ex.getMessage());
            return false;
        }
        active.put(p.getUniqueId(), snap);
        return true;
    }

    /** Descarta un respaldo SIN aplicarlo (solo cuando el jugador nunca fue modificado). */
    public void discard(UUID id) {
        active.remove(id);
        File f = file(id);
        if (f.exists() && !f.delete()) f.deleteOnExit();
    }

    public Location originalLocation(UUID id) {
        PlayerSnapshot s = load(id);
        return s == null ? null : s.location();
    }

    private PlayerSnapshot load(UUID id) {
        PlayerSnapshot s = active.get(id);
        if (s != null) return s;
        File f = file(id);
        if (!f.exists()) return null;
        try {
            s = PlayerSnapshot.fromYaml(YamlConfiguration.loadConfiguration(f));
            active.put(id, s);
            return s;
        } catch (Exception ex) {
            plugin.getLogger().severe("Respaldo ilegible para " + id + ": " + ex.getMessage());
            return null;
        }
    }

    /**
     * Restaura al jugador y borra el respaldo.
     * @param destination ubicación de destino o null para la ubicación original
     */
    public boolean restore(Player p, Location destination) {
        PlayerSnapshot s = load(p.getUniqueId());
        if (s == null) return false;
        s.apply(p, destination);
        active.remove(p.getUniqueId());
        File f = file(p.getUniqueId());
        if (f.exists() && !f.delete()) f.deleteOnExit();
        return true;
    }

    /** Recupera a jugadores que quedaron con un respaldo pendiente (crash o apagado inesperado). */
    public void recoverIfPending(Player p) {
        if (plugin.getDuels().isInDuel(p.getUniqueId()) || plugin.getKits().isEditing(p.getUniqueId())) return;
        if (file(p.getUniqueId()).exists() && restore(p, null)) {
            plugin.send(p, "recovered");
        }
    }
}
