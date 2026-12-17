package ru.BirkaSQ.utils.anticheat;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DesignText {
    private static final Pattern HEX = Pattern.compile("&#([0-9a-fA-F]{6})");
    private static final String CODES = "0123456789abcdefklmnor";

    private DesignText() {}

    public static String legacy(String template) {
        String expanded = HEX.matcher(template).replaceAll(match -> {
            StringBuilder result = new StringBuilder("§x");
            for (char c : match.group(1).toCharArray()) result.append('§').append(c);
            return Matcher.quoteReplacement(result.toString());
        });
        char[] chars = expanded.toCharArray();
        for (int i = 0; i + 1 < chars.length; i++) {
            if (chars[i] != '&') continue;
            char code = Character.toLowerCase(chars[i + 1]);
            if (CODES.indexOf(code) >= 0) {
                chars[i] = '§';
                chars[++i] = code;
            }
        }
        return new String(chars);
    }

    /** Legacy inventory titles must fit without cutting a color sequence. */
    public static String title(String rendered) {
        int length = 0;
        while (length < rendered.length()) {
            int width = rendered.charAt(length) == '§' && length + 1 < rendered.length()
                    ? (Character.toLowerCase(rendered.charAt(length + 1)) == 'x' ? 14 : 2)
                    : Character.charCount(rendered.codePointAt(length));
            if (length + width > 32 || length + width > rendered.length()) break;
            length += width;
        }
        String title = rendered.substring(0, length);
        return title.endsWith("§") ? title.substring(0, length - 1) : title;
    }
}
