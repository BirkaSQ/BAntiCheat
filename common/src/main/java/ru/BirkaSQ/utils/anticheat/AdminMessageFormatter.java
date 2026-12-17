package ru.BirkaSQ.utils.anticheat;

import net.kyori.adventure.text.Component;
import ru.BirkaSQ.GrimAPI;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Adapted from BBans's MessageFormatter for BAntiCheat's shared configuration and Adventure chat. */
public final class AdminMessageFormatter {
    private static final String DEFAULT_PREFIX = "&8[&cBAntiCheat&8] &7";
    private static final Pattern PLACEHOLDERS = Pattern.compile("\\{([a-zA-Z0-9-]+)}");
    private static final String DEFAULT_DATE_PATTERN = "dd.MM.yyyy HH:mm";

    private AdminMessageFormatter() {}

    public static String setting(String path, String fallback) {
        return GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse(path, fallback);
    }

    private static String template(String path, String fallback) {
        return setting(path, fallback).replace("{prefix}", setting("prefix", DEFAULT_PREFIX));
    }

    public static Component message(String path, String fallback, Object... keyValues) {
        String raw = setting(path, fallback);
        if (path.startsWith("admin.") && raw.startsWith("{prefix}")) {
            raw = raw.substring("{prefix}".length()).stripLeading();
            boolean error = raw.startsWith("&c");
            boolean heading = path.endsWith(".title") || path.equals("admin.status");
            if (error) raw = raw.substring(2);
            raw = designTemplate(error ? "chat.error" : heading ? "chat.heading" : "chat.information") + raw;
        }
        Component out = MessageUtil.miniMessage(raw.replace("{prefix}", setting("prefix", DEFAULT_PREFIX)));
        for (var entry : pairs(keyValues).entrySet()) {
            out = out.replaceText(builder -> builder.matchLiteral("{" + entry.getKey() + "}")
                    .replacement(Component.text(entry.getValue())));
        }
        return out;
    }

    public static String text(String path, String fallback, Object... keyValues) {
        return formatLegacy(template(path, fallback), keyValues);
    }

    public static String design(String key, Object... values) {
        Object fallback = DesignDefaults.get(key);
        return formatLegacy(setting("design." + key, fallback instanceof String value ? value : ""), values);
    }

    public static Component designMessage(String key, Object... values) {
        return message("design." + key, designTemplate(key), values);
    }

    public static String designTemplate(String key) {
        Object fallback = DesignDefaults.get(key);
        return setting("design." + key, fallback instanceof String value ? value : "");
    }

    public static List<String> designLines(String key, Object... values) {
        List<String> configured = GrimAPI.INSTANCE.getConfigManager().getConfig().getStringList("design." + key);
        if (configured != null && !configured.isEmpty()) return configured.stream().map(line -> formatLegacy(line, values)).toList();
        Object fallback = DesignDefaults.get(key);
        if (!(fallback instanceof List<?> lines)) return List.of();
        return lines.stream().filter(String.class::isInstance).map(String.class::cast)
                .map(line -> formatLegacy(line, values)).toList();
    }

    private static String formatLegacy(String template, Object... values) {
        String out = DesignText.legacy(template);
        Matcher placeholders = PLACEHOLDERS.matcher(out);
        Map<String, String> pairs = pairs(values);
        return placeholders.replaceAll(match -> Matcher.quoteReplacement(
                pairs.getOrDefault(match.group(1), match.group()).replace("§", "")));
    }

    private static final class DesignDefaults {
        private static final Map<?, ?> CONFIG = load();

        private static Map<?, ?> load() {
            try (InputStream stream = AdminMessageFormatter.class.getResourceAsStream("/moderation-design.yml")) {
                if (stream == null) return Map.of();
                Object value = new Yaml(new SafeConstructor(new LoaderOptions()))
                        .load(new InputStreamReader(stream, StandardCharsets.UTF_8));
                return value instanceof Map<?, ?> map ? map : Map.of();
            } catch (java.io.IOException e) {
                throw new IllegalStateException("Could not load moderation design", e);
            }
        }

        private static Object get(String path) {
            Object value = CONFIG;
            for (String part : path.split("\\.")) {
                if (!(value instanceof Map<?, ?> map)) return null;
                value = map.get(part);
            }
            return value;
        }
    }

    private static Map<String, String> pairs(Object... keyValues) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            Object value = keyValues[i + 1];
            map.put(String.valueOf(keyValues[i]), value == null ? "" : value.toString());
        }
        return map;
    }

    public static String formatDate(Instant instant) {
        DateTimeFormatter formatter;
        try {
            formatter = DateTimeFormatter.ofPattern(setting("admin.date-format", DEFAULT_DATE_PATTERN));
        } catch (IllegalArgumentException ignored) {
            formatter = DateTimeFormatter.ofPattern(DEFAULT_DATE_PATTERN);
        }
        return formatter.withZone(ZoneId.systemDefault()).format(instant);
    }
}
