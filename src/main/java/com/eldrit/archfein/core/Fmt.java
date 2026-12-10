package com.eldrit.archfein.core;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Numbers the way SkyBlock players write them: 1.2k, 30M, 1.5B. */
public final class Fmt {
    private static final Pattern SHORT = Pattern.compile("^\\s*([\\d,]*\\.?\\d+)\\s*([kmbt]?)\\s*$", Pattern.CASE_INSENSITIVE);

    private Fmt() {
    }

    /** 1234 → "1.2k", 30000000 → "30M". */
    public static String coins(double value) {
        double abs = Math.abs(value);
        String sign = value < 0 ? "-" : "";
        if (abs < 1_000) return sign + Math.round(abs);
        String[] units = {"k", "M", "B", "T"};
        double scaled = abs;
        int unit = -1;
        while (scaled >= 1_000 && unit < units.length - 1) {
            scaled /= 1_000;
            unit++;
        }
        String number = String.format(Locale.ROOT, scaled >= 100 ? "%.0f" : scaled >= 10 ? "%.1f" : "%.2f", scaled);
        if (number.contains(".")) number = number.replaceAll("0+$", "").replaceAll("\\.$", "");
        return sign + number + units[unit];
    }

    /** Like {@link #coins} but always signed: "+1.2M", "-30M", "0". */
    public static String signedCoins(double value) {
        if (Math.round(value) == 0) return "0";
        return (value > 0 ? "+" : "") + coins(value);
    }

    /** "30m", "1.5b", "250k", "30,000,000" → coins; -1 when it isn't a number. */
    public static long parseCoins(String text) {
        if (text == null) return -1;
        Matcher m = SHORT.matcher(text);
        if (!m.matches()) return -1;
        try {
            double number = Double.parseDouble(m.group(1).replace(",", ""));
            double factor = switch (m.group(2).toLowerCase(Locale.ROOT)) {
                case "k" -> 1e3;
                case "m" -> 1e6;
                case "b" -> 1e9;
                case "t" -> 1e12;
                default -> 1;
            };
            return Math.round(number * factor);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** 1,234,567 with separators. */
    public static String whole(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    /** "2h 5m", "12m 4s", "9s". */
    public static String duration(long millis) {
        long seconds = Math.max(0, millis) / 1000;
        long hours = seconds / 3600;
        long minutes = seconds / 60 % 60;
        if (hours > 0) return hours + "h " + minutes + "m";
        if (minutes > 0) return minutes + "m " + seconds % 60 + "s";
        return seconds + "s";
    }

    /** "just now", "5m ago", "3h ago", "2d ago". */
    public static String ago(long millis) {
        long seconds = Math.max(0, millis) / 1000;
        if (seconds < 30) return "just now";
        if (seconds < 3600) return Math.max(1, seconds / 60) + "m ago";
        if (seconds < 86_400) return seconds / 3600 + "h ago";
        return seconds / 86_400 + "d ago";
    }

    /** 0.5 → "50%". */
    public static String percent(double fraction) {
        return String.format(Locale.ROOT, "%.1f%%", fraction * 100).replace(".0%", "%");
    }
}
