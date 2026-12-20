package io.th0rgal.oraxen.configs;

import io.th0rgal.oraxen.glyphs.ReferenceGlyph;
import io.th0rgal.oraxen.utils.logs.Logs;
import org.bukkit.configuration.ConfigurationSection;

import java.util.*;

final class GlyphTemplates {
    private static final List<String> properties = List.of("height", "ascent", "font");
    private final Map<String, ConfigurationSection> definitions = new HashMap<>();
    private final Set<String> referenced = new HashSet<>();
    private final List<Runnable> cleanup = new ArrayList<>();

    void index(String name, ConfigurationSection section) {
        definitions.put(name, section);
        String template = section.getString("template");
        if (template != null)
            referenced.add(template);
    }

    boolean isTemplateOnly(String name, ConfigurationSection section) {
        return referenced.contains(name) && !section.contains("texture") && !section.contains("bitmap")
                && !ReferenceGlyph.isReferenceGlyph(section);
    }

    void apply(String name, ConfigurationSection glyph) {
        String template = glyph.getString("template");
        if (template == null)
            return;

        Set<String> visited = new HashSet<>();
        visited.add(name);
        while (template != null) {
            if (!visited.add(template)) {
                Logs.logWarning("Circular template reference at '<blue>" + template + "</blue>' for glyph '<blue>" + name + "</blue>'.");
                return;
            }
            ConfigurationSection parent = definitions.get(template);
            if (parent == null) {
                Logs.logWarning("Unknown template '<blue>" + template + "</blue>' for glyph '<blue>" + name + "</blue>'.");
                return;
            }
            for (String property : properties) {
                if (!glyph.contains(property) && parent.contains(property)) {
                    glyph.set(property, parent.get(property));
                    cleanup.add(() -> glyph.set(property, null));
                }
            }
            template = parent.getString("template");
        }
    }

    // Generated characters can trigger a save. Keep inherited values out of the glyph file.
    void removeInheritedValues() {
        cleanup.forEach(Runnable::run);
        cleanup.clear();
    }
}
