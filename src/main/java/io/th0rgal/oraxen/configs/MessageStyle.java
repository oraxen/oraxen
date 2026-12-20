package io.th0rgal.oraxen.configs;

import io.th0rgal.oraxen.utils.AdventureUtils;
import io.th0rgal.oraxen.utils.MessageCopy;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

import java.util.Locale;

public enum MessageStyle {
    INFO(0x529ced),
    SUCCESS(0x55ffa4),
    WARNING(0xfacc43),
    ERROR(0xfa4943),
    ACCENT(0x43c9fa);

    public final TextColor color;
    final String hex;
    final String tag;

    MessageStyle(int rgb) {
        color = TextColor.color(rgb);
        hex = color.asHexString().toLowerCase(Locale.ROOT);
        tag = "<" + hex + ">";
    }

    private static final TagResolver PALETTE;

    static {
        TagResolver.Builder builder = TagResolver.builder();
        for (MessageStyle style : values())
            builder.tag(style.name().toLowerCase(Locale.ROOT), Tag.styling(style.color));
        PALETTE = builder.build();
    }

    // Keep these tags local to plugin feedback. Items, chat and user templates have their own resolvers.
    public static Component parse(String template, TagResolver... placeholders) {
        return AdventureUtils.MINI_MESSAGE.deserialize(MessageCopy.enforce(template), PALETTE, TagResolver.resolver(placeholders));
    }

    public static Component parseRaw(String template, TagResolver... placeholders) {
        return AdventureUtils.MINI_MESSAGE.deserialize(template, PALETTE, TagResolver.resolver(placeholders));
    }

    public static TagResolver value(String key, Object value) {
        return Placeholder.component(key, Component.text(String.valueOf(value), ACCENT.color));
    }

    public Component prefixed(String template, TagResolver... placeholders) {
        return parse("<prefix>" + tag + template, placeholders);
    }
}
