package com.craftwarmc.duels;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Utilidades de texto: colores (&a y &#rrggbb) y reemplazo de placeholders. */
public final class Text {
    private static final Pattern HEX = Pattern.compile("&#([A-Fa-f0-9]{6})");

    private Text() {}

    public static String color(String s) {
        if (s == null) return "";
        Matcher m = HEX.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String rep = net.md_5.bungee.api.ChatColor.of("#" + m.group(1)).toString();
            m.appendReplacement(sb, Matcher.quoteReplacement(rep));
        }
        m.appendTail(sb);
        return org.bukkit.ChatColor.translateAlternateColorCodes('&', sb.toString());
    }

    public static List<String> color(List<String> list) {
        List<String> out = new ArrayList<>();
        if (list == null) return out;
        for (String s : list) out.add(color(s));
        return out;
    }

    /** Reemplaza pares clave/valor: replace(s, "%player%", "Steve"). */
    public static String replace(String s, String... pairs) {
        if (s == null) return "";
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            s = s.replace(pairs[i], pairs[i + 1] == null ? "" : pairs[i + 1]);
        }
        return s;
    }

    public static List<String> replace(List<String> list, String... pairs) {
        List<String> out = new ArrayList<>();
        if (list == null) return out;
        for (String s : list) out.add(replace(s, pairs));
        return out;
    }

    public static String time(int seconds) {
        if (seconds < 0) seconds = 0;
        return (seconds / 60) + ":" + String.format("%02d", seconds % 60);
    }
}
