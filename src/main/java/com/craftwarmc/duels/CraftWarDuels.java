package com.craftwarmc.duels;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** CraftWarDuels - Desarrollado por CraftWarMC. */
public class CraftWarDuels extends JavaPlugin {
    private YamlConfiguration messages;
    private YamlConfiguration menus;
    private SnapshotManager snapshots;
    private KitManager kits;
    private ArenaManager arenas;
    private NpcManager npcs;
    private DuelManager duels;
    private MenuManager menuManager;
    private ChatInput chatInput;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        for (String f : new String[]{"messages.yml", "menus.yml", "kits.yml", "arenas.yml", "npcs.yml"}) {
            if (!new File(getDataFolder(), f).exists()) saveResource(f, false);
        }
        loadYaml();

        snapshots = new SnapshotManager(this);
        kits = new KitManager(this);
        arenas = new ArenaManager(this);
        npcs = new NpcManager(this);
        duels = new DuelManager(this);
        menuManager = new MenuManager(this);
        chatInput = new ChatInput(this);

        kits.load();
        arenas.load();
        npcs.load();

        Bukkit.getPluginManager().registerEvents(new MenuListener(this), this);
        Bukkit.getPluginManager().registerEvents(new DuelListener(this), this);
        Bukkit.getPluginManager().registerEvents(new NpcListener(this), this);

        PluginCommand cmd = getCommand("cwduels");
        if (cmd != null) {
            DuelCommand dc = new DuelCommand(this);
            cmd.setExecutor(dc);
            cmd.setTabCompleter(dc);
        }

        duels.start();
        npcs.start();

        // /reload o reinicio con jugadores conectados: recupera respaldos pendientes
        for (Player p : Bukkit.getOnlinePlayers()) snapshots.recoverIfPending(p);
        getLogger().info("CraftWarDuels activado (CraftWarMC).");
    }

    @Override
    public void onDisable() {
        if (duels != null) duels.shutdown();
        if (npcs != null) npcs.shutdown();
        if (chatInput != null) chatInput.clear();
        if (kits != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (kits.isEditing(p.getUniqueId())) kits.cancelEdit(p);
            }
        }
    }

    private void loadYaml() {
        messages = load("messages.yml");
        menus = load("menus.yml");
    }

    /** Carga un YAML de la carpeta del plugin usando el del jar como valores por defecto. */
    private YamlConfiguration load(String name) {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(new File(getDataFolder(), name));
        if (getResource(name) != null) {
            y.setDefaults(YamlConfiguration.loadConfiguration(
                    new InputStreamReader(getResource(name), StandardCharsets.UTF_8)));
        }
        return y;
    }

    public void reloadAll() {
        reloadConfig();
        loadYaml();
        kits.load();
        arenas.load();
        npcs.reload();
    }

    // ------------------------------------------------------------------ getters
    public YamlConfiguration getMenus() { return menus; }
    public SnapshotManager getSnapshots() { return snapshots; }
    public KitManager getKits() { return kits; }
    public ArenaManager getArenas() { return arenas; }
    public NpcManager getNpcs() { return npcs; }
    public DuelManager getDuels() { return duels; }
    public MenuManager getMenuManager() { return menuManager; }
    public ChatInput getChatInput() { return chatInput; }

    // ------------------------------------------------------------------ mensajes
    public String msg(String key, String... pairs) {
        String s = messages.getString(key);
        if (s == null) s = "&cMensaje faltante: " + key;
        return Text.color(Text.replace(s, pairs));
    }

    public String prefixed(String key, String... pairs) {
        return Text.color(messages.getString("prefix", "")) + msg(key, pairs);
    }

    public void send(CommandSender to, String key, String... pairs) {
        if (to != null) to.sendMessage(prefixed(key, pairs));
    }

    public boolean setMessage(String key, String text) {
        if (!messages.isString(key)) return false;
        messages.set(key, text);
        try {
            messages.save(new File(getDataFolder(), "messages.yml"));
        } catch (IOException ex) {
            getLogger().warning("No se pudo guardar messages.yml: " + ex.getMessage());
        }
        return true;
    }

    public void sound(Player p, String key) {
        String s = getConfig().getString("sounds." + key, "");
        if (s == null || s.isEmpty()) return;
        try {
            p.playSound(p.getLocation(), s, 1f, 1f);
        } catch (Exception ignored) {
            // sonido inválido en esta versión
        }
    }

    public void actionBar(Player p, String text) {
        p.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(text));
    }

    /** Cambia un valor de config.yml conservando los comentarios del archivo. */
    public void setConfigValue(String path, String value) {
        File f = new File(getDataFolder(), "config.yml");
        boolean done = false;
        try {
            List<String> lines = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
            String[] parts = path.split("\\.");
            String last = parts[parts.length - 1];
            int idx = -1;
            if (parts.length == 1) {
                for (int i = 0; i < lines.size(); i++) {
                    if (lines.get(i).startsWith(last + ":")) { idx = i; break; }
                }
            } else {
                int start = -1;
                for (int i = 0; i < lines.size(); i++) {
                    if (lines.get(i).matches("^" + Pattern.quote(parts[0]) + ":\\s*(#.*)?$")) { start = i; break; }
                }
                for (int i = start + 1; start >= 0 && i < lines.size(); i++) {
                    String l = lines.get(i);
                    if (!l.isEmpty() && !l.startsWith(" ") && !l.startsWith("#")) break;
                    if (l.matches("^\\s+" + Pattern.quote(last) + ":.*")) { idx = i; break; }
                }
            }
            if (idx >= 0) {
                Matcher m = Pattern.compile("^(\\s*" + Pattern.quote(last) + ":\\s*)(\\S+)(.*)$").matcher(lines.get(idx));
                if (m.matches()) {
                    lines.set(idx, m.group(1) + value + m.group(3));
                    Files.write(f.toPath(), lines, StandardCharsets.UTF_8);
                    done = true;
                }
            }
        } catch (IOException ex) {
            getLogger().warning("No se pudo editar config.yml: " + ex.getMessage());
        }
        if (!done) {
            Object v = value;
            if (value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false")) v = Boolean.parseBoolean(value);
            else if (value.matches("-?\\d+")) v = Integer.parseInt(value);
            getConfig().set(path, v);
            saveConfig();
        }
        reloadConfig();
    }
}
