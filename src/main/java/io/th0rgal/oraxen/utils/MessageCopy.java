package io.th0rgal.oraxen.utils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Applies Oraxen's user-facing sentence conventions to plugin-authored messages.
 * Messages use complete sentences with terminal periods, dynamic values use the cyan accent color,
 * decorative quotes and exclamation marks are removed, and prose does not introduce values with colons.
 */
public final class MessageCopy {
    private static final String VALUE_NAMES = "amount|armor_layer_file|argument|count|datapack_name|delay|deleted|disc|failed|file|files|first_armor_prefix|hud_id|id|item|limit|minecraft_type|missing|name|option|os|permission|player|plugin|recipe|registry|reloaded|second_armor_prefix|sounds|state|time|type|types|uri|url|usage|value|version";
    private static final Pattern SINGLE_QUOTED_TEXT = Pattern.compile("(?<![\\w'])'([^'\\n]{1,120})'(?![\\w'])");
    private static final Pattern VALUE_PLACEHOLDER = Pattern.compile("<(" + VALUE_NAMES + ")>");
    private static final Pattern VALUE_AFTER_COLON = Pattern.compile("[:：]\\s+(?=<(?:" + VALUE_NAMES + ")>)");
    private static final Pattern CLOSING_TAG_AT_END = Pattern.compile("(</[^>]+>)$");
    private static final String ACCENT = "<#43c9fa>";
    private static final String ACCENT_CLOSE = "</#43c9fa>";

    private MessageCopy() {
    }

    public static String enforce(String text) {
        if (text == null || text.isEmpty()) return text;
        text = text.replace("<#43fa8c>", ACCENT).replace("<#fa4362>", ACCENT)
                .replace("<accent>", ACCENT).replace("</accent>", ACCENT_CLOSE);
        text = VALUE_AFTER_COLON.matcher(text).replaceAll(" ");
        for (String highlight : new String[]{"blue", "gold", "red"}) {
            text = text.replace("'<" + highlight + ">", "<" + highlight + ">")
                    .replace("</" + highlight + ">'", "</" + highlight + ">")
                    .replace("\"<" + highlight + ">", "<" + highlight + ">")
                    .replace("</" + highlight + ">\"", "</" + highlight + ">");
        }
        text = unquoteValues(text);
        text = colorValues(text);
        text = transformTextNodes(text);
        text = text.replaceAll("\\.\\s*\\.", ".");
        return text.indexOf('\n') == -1 ? finishSentence(text) : text;
    }

    private static String unquoteValues(String text) {
        for (String name : VALUE_NAMES.split("\\|")) {
            if (name.equals("minecraft_type")) continue;
            String tag = "<" + name + ">";
            text = text.replace("\"" + tag + "\"", tag).replace("'" + tag + "'", tag);
        }
        return text;
    }

    private static String colorValues(String text) {
        Matcher matcher = VALUE_PLACEHOLDER.matcher(text);
        StringBuilder result = new StringBuilder();
        int position = 0;
        while (matcher.find()) {
            result.append(text, position, matcher.start());
            boolean colored = result.toString().endsWith(ACCENT);
            if (!colored) result.append(ACCENT);
            result.append(matcher.group());
            if (!colored) result.append(ACCENT_CLOSE);
            position = matcher.end();
        }
        result.append(text.substring(position));
        return result.toString();
    }

    private static String transformTextNodes(String text) {
        StringBuilder result = new StringBuilder();
        int position = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) != '<') continue;
            int end = findTagEnd(text, i);
            if (end == -1) continue;
            result.append(transformText(text.substring(position, i)));
            result.append(text, i, end + 1);
            position = end + 1;
            i = end;
        }
        result.append(transformText(text.substring(position)));
        return result.toString();
    }

    private static int findTagEnd(String text, int start) {
        char quote = 0;
        for (int i = start + 1; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == quote) quote = 0;
            } else if (c == '\'' || c == '"') quote = c;
            else if (c == '>') return i;
        }
        return -1;
    }

    private static String stripTags(String text) {
        StringBuilder result = new StringBuilder();
        int position = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) != '<') continue;
            int end = findTagEnd(text, i);
            if (end == -1) continue;
            result.append(text, position, i);
            position = end + 1;
            i = end;
        }
        result.append(text.substring(position));
        return result.toString();
    }

    private static String transformText(String text) {
        text = text.replace("ResourcePack", "resource pack")
                .replaceAll("(?i)\\bresourcepack\\b", "resource pack")
                .replace('!', '.')
                .replace('！', '.')
                .replace("...", ".")
                .replace('…', '.');
        return SINGLE_QUOTED_TEXT.matcher(text).replaceAll("$1");
    }

    private static String finishSentence(String text) {
        String visible = stripTags(text).trim();
        if (visible.isEmpty() || visible.endsWith(".") || visible.endsWith("。") || visible.endsWith("?"))
            return text;

        StringBuilder end = new StringBuilder();
        java.util.List<String> closingTags = new java.util.ArrayList<>();
        String core = text;
        Matcher closing = CLOSING_TAG_AT_END.matcher(core);
        while (closing.find()) {
            closingTags.add(0, closing.group(1));
            core = core.substring(0, closing.start());
            closing = CLOSING_TAG_AT_END.matcher(core);
        }
        int index = 0;
        while (index < closingTags.size() && isAccentClose(closingTags.get(index))) index++;
        for (int i = 0; i < index; i++) end.append(closingTags.get(i));
        end.append('.');
        for (int i = index; i < closingTags.size(); i++) end.append(closingTags.get(i));
        return core + end;
    }

    private static boolean isAccentClose(String tag) {
        return tag.equals(ACCENT_CLOSE) || tag.equals("</accent>")
                || tag.equals("</blue>") || tag.equals("</gold>") || tag.equals("</red>");
    }
}
