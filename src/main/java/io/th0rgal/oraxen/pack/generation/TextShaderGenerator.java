package io.th0rgal.oraxen.pack.generation;

import io.th0rgal.oraxen.OraxenPlugin;
import io.th0rgal.oraxen.configs.Settings;
import io.th0rgal.oraxen.glyphs.AnimatedGlyph;
import io.th0rgal.oraxen.utils.HashUtils;
import io.th0rgal.oraxen.utils.VersionUtil;
import io.th0rgal.oraxen.utils.logs.Logs;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Generates animated glyph and scoreboard shaders.
 * Extracted from ResourcePack to reduce class size.
 *
 * <p>All shader output is written via {@link ResourcePack#writeStringToVirtual},
 * which is a public static method that remains in ResourcePack.
 */
class TextShaderGenerator {

    // --- Records ---

    record TextShaderFeatures(boolean animatedGlyphs) {
        boolean anyEnabled() {
            return animatedGlyphs;
        }
    }

    private record VertexShaderConfig(
            String fogDistanceInit,
            String vertexColorInit,
            String vertexColorAnimated,
            String moduloExpr
    ) {}

    // --- State ---

    private boolean textShadersGenerated = false;
    private boolean baseShadersSkipped = false;
    private TextShaderFeatures textShaderFeatures = null;
    private final List<ShaderOverlay> generatedOverlays = new ArrayList<>();
    private final List<ShaderOverlay> scoreboardBackgroundOverlays = new ArrayList<>();
    private final Map<String, String> generatedCoreShaderHashes = new HashMap<>();

    // Common uniform definitions for shader JSON
    private static final String UNIFORM_MATRIX = """
                        { "name": "ModelViewMat", "type": "matrix4x4", "count": 16, "values": [ 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0 ] },
                        { "name": "ProjMat", "type": "matrix4x4", "count": 16, "values": [ 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0 ] },
                        { "name": "ColorModulator", "type": "float", "count": 4, "values": [ 1.0, 1.0, 1.0, 1.0 ] }""";
    private static final String UNIFORM_FOG = """
                        { "name": "FogStart", "type": "float", "count": 1, "values": [ 0.0 ] },
                        { "name": "FogEnd", "type": "float", "count": 1, "values": [ 1.0 ] },
                        { "name": "FogColor", "type": "float", "count": 4, "values": [ 0.0, 0.0, 0.0, 0.0 ] },
                        { "name": "FogShape", "type": "int", "count": 1, "values": [ 0 ] }""";
    private static final String UNIFORM_GAMETIME = """
                        { "name": "GameTime", "type": "float", "count": 1, "values": [ 0.0 ] }""";
    private static final String UNIFORM_SCREENSIZE = """
                        { "name": "ScreenSize", "type": "float", "count": 2, "values": [ 1.0, 1.0 ] }""";

    // --- Public API ---

    void reset() {
        textShadersGenerated = false;
        baseShadersSkipped = false;
        textShaderFeatures = null;
        generatedOverlays.clear();
        scoreboardBackgroundOverlays.clear();
        generatedCoreShaderHashes.clear();
    }

    List<ShaderOverlay> getGeneratedOverlays() {
        List<ShaderOverlay> overlays = new ArrayList<>();
        for (ShaderOverlay overlay : ShaderOverlay.values()) {
            if (generatedOverlays.contains(overlay) || scoreboardBackgroundOverlays.contains(overlay))
                overlays.add(overlay);
        }
        return List.copyOf(overlays);
    }

    Map<String, String> getGeneratedCoreShaderHashes() {
        return Map.copyOf(generatedCoreShaderHashes);
    }

    /**
     * Where text shaders should be emitted. Replaces the old
     * {@code (boolean skipBaseShaders, int minOverlayPackFormat)} pair so
     * callers cannot construct invalid combinations.
     */
    enum ShaderEmissionMode {
        /** Single-pack: emit base shaders for the server's pack format. */
        BASE_ONLY,
        /** Multi-version on 1.21.4+ server: skip base shaders, emit only overlays >= 1.21.4. */
        OVERLAY_ONLY_1214_PLUS,
        /**
         * Multi-version on a legacy (1.20-1.21.3) server: emit base shaders for the
         * server's legacy format AND overlays >= 1.21.4 so newer clients matched to
         * the 1.21.4+ overlay still get the modern GLSL variant. Without this, legacy
         * clients on a multi-version pack would silently lose animated glyph rendering
         * because base shaders would be skipped entirely.
         */
        BASE_PLUS_1214_OVERLAYS
    }

    void maybeGenerateTextShaders(boolean hasAnimatedGlyphs, ShaderEmissionMode mode) {
        if (textShadersGenerated) return;

        TextShaderFeatures features = resolveTextShaderFeatures(hasAnimatedGlyphs);
        if (!features.anyEnabled()) return;

        boolean skipBaseShaders = mode == ShaderEmissionMode.OVERLAY_ONLY_1214_PLUS;
        int minOverlayPackFormat = (mode == ShaderEmissionMode.OVERLAY_ONLY_1214_PLUS
                || mode == ShaderEmissionMode.BASE_PLUS_1214_OVERLAYS)
                ? TextShaderTarget.PACK_FORMAT_1_21_4
                : 0;

        this.baseShadersSkipped = skipBaseShaders;
        TextShaderTarget target = TextShaderTarget.current();
        generateTextShaders(target, features, skipBaseShaders, minOverlayPackFormat);
        textShaderFeatures = features;
        textShadersGenerated = true;
    }

    void hideScoreboardNumbers() {
        if (OraxenPlugin.get().getPacketAdapter().isEnabled()
                && VersionUtil.atOrAbove("1.20.3")) {
            OraxenPlugin.get().getPacketAdapter().registerScoreboardListener();
        } else { // No packet adapter available; rely on shaders
            TextShaderTarget target = TextShaderTarget.current();
            if (target.isAtLeast("26")) {
                Logs.logWarning("Shader-based scoreboard number hiding is not supported on 26.x+.");
                Logs.logWarning("Packet-based scoreboard number hiding is unavailable on this server.");
                if (!textShadersGenerated) {
                    ResourcePack.deleteFileFromVirtualAndDisk("assets/minecraft/shaders/core/", "rendertype_text.json");
                    ResourcePack.deleteFileFromVirtualAndDisk("assets/minecraft/shaders/core/", "rendertype_text.vsh");
                }
            } else if (baseShadersSkipped) {
                // Base text shaders were skipped (multi-version mode); the combined text+scoreboard
                // shader would leak 1.21.4+ format into 1.21.3- packs, but the standalone scoreboard
                // shader uses #version 150 and is safe for all client versions.
                writeGeneratedCoreShader("assets/minecraft/shaders/core/", "rendertype_text.json", getScoreboardJson());
                writeGeneratedCoreShader("assets/minecraft/shaders/core/", "rendertype_text.vsh", getScoreboardVsh());
                // Overlay shader files written by generateTextShadersForTarget() at
                // overlay_*/assets/minecraft/shaders/core/rendertype_text.* are
                // animation-only and would otherwise hide the base scoreboard
                // shader from clients matched to those overlays. Re-emit per-overlay
                // combined (animation+scoreboard) shaders using each overlay's target,
                // so 1.21.4+ clients keep both effects and scoreboard number hiding.
                if (textShadersGenerated && textShaderFeatures != null && !generatedOverlays.isEmpty()) {
                    for (ShaderOverlay overlay : generatedOverlays) {
                        TextShaderTarget overlayTarget = TextShaderTarget.forVersion(overlay.representativeVersion());
                        if (overlayTarget.isAtLeast("26")) continue; // 26+ uses pipeline metadata, not shader override
                        String overlayShaderPath = overlay.directory() + "/assets/minecraft/shaders/core/";
                        writeGeneratedCoreShader(overlayShaderPath, "rendertype_text.vsh",
                                getCombinedVertexShader(overlayTarget, textShaderFeatures));
                        writeGeneratedCoreShader(overlayShaderPath, "rendertype_text.json",
                                getCombinedShaderJson(overlayTarget));
                    }
                }
            } else if (textShadersGenerated) {
                boolean hasAnimatedGlyphs = !OraxenPlugin.get().getFontManager().getAnimatedGlyphs().isEmpty();
                TextShaderFeatures features = textShaderFeatures != null
                        ? textShaderFeatures
                        : resolveTextShaderFeatures(hasAnimatedGlyphs);
                writeGeneratedCoreShader("assets/minecraft/shaders/core/", "rendertype_text.vsh",
                        getCombinedVertexShader(target, features));
                writeGeneratedCoreShader("assets/minecraft/shaders/core/", "rendertype_text.json",
                        getCombinedShaderJson(target));
                Logs.logInfo("Using combined text + scoreboard hiding shaders");
            } else {
                writeGeneratedCoreShader("assets/minecraft/shaders/core/", "rendertype_text.json", getScoreboardJson());
                writeGeneratedCoreShader("assets/minecraft/shaders/core/", "rendertype_text.vsh", getScoreboardVsh());
            }
        }
    }

    void hideScoreboardOrTablistBackgrounds() {
        if (!Settings.HIDE_SCOREBOARD_BACKGROUND.toBool()) return;

        // Overlays only apply to 1.20.2+ clients; legacy servers keep their pack free of overlay metadata.
        if (ShaderOverlay.forPackFormat(TextShaderTarget.current().packFormat()) == null) {
            Logs.logWarning("Hiding the scoreboard background requires a 1.20.2+ server and 1.21.2+ clients.");
            return;
        }

        for (ShaderOverlay overlay : ShaderOverlay.values()) {
            writeGeneratedCoreShader(overlay.directory() + "/assets/minecraft/shaders/core/", "gui.vsh",
                    getScoreboardBackgroundShader(overlay));
            if (!scoreboardBackgroundOverlays.contains(overlay)) scoreboardBackgroundOverlays.add(overlay);
        }
    }

    /**
     * Builds core/gui.vsh for one overlay. Clients before 1.21.2 have no gui shader and ignore the file.
     * Each variant matches the vanilla uniform and attribute interface of its format group.
     */
    static String getScoreboardBackgroundShader(ShaderOverlay overlay) {
        String header = switch (overlay) {
            case V1_20_2, V1_21_4 -> """
                    #version 150

                    uniform mat4 ModelViewMat;
                    uniform mat4 ProjMat;

                    in vec3 Position;
                    in vec4 Color;

                    out vec4 vertexColor;
                    """;
            case V1_21_6, V26, V26_2 -> """
                    #version 150
                    #moj_import <minecraft:dynamictransforms.glsl>
                    #moj_import <minecraft:projection.glsl>

                    in vec3 Position;
                    in vec4 Color;

                    out vec4 vertexColor;
                    """;
            case V26_3, V26_4 -> """
                    #version 330
                    #extension GL_ARB_separate_shader_objects : require
                    #include <minecraft:dynamictransforms.glsl>
                    #include <minecraft:projection.glsl>

                    layout(location = 0) in vec3 Position;
                    layout(location = 1) in vec4 Color;

                    layout(location = 0) out vec4 vertexColor;
                    """;
        };
        // GUI depth depends on draw order since 1.21.6, so match the sidebar's fixed fill colors instead:
        // black at 30% (body) and 40% (title). Chat, F3 and screen backgrounds use other colors.
        return header + """

                bool oraxen_isScoreboardBackground(vec4 position, vec4 color) {
                    bool black = all(lessThan(color.rgb, vec3(0.002)));
                    bool sidebarAlpha = abs(color.a - 76.0 / 255.0) < 0.002 || abs(color.a - 102.0 / 255.0) < 0.002;
                    return black && sidebarAlpha && position.x > 0.0 && position.y > -0.8 && position.y < 0.8;
                }

                void main() {
                    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
                    vertexColor = Color;
                    if (oraxen_isScoreboardBackground(gl_Position, Color)) {
                        vertexColor.a = 0.0;
                    }
                }
                """;
    }

    // --- Internal methods ---

    TextShaderFeatures resolveTextShaderFeatures(boolean hasAnimatedGlyphs) {
        return new TextShaderFeatures(hasAnimatedGlyphs);
    }

    private void generateTextShaders(TextShaderTarget target, TextShaderFeatures features, boolean skipBaseShaders, int minOverlayPackFormat) {
        ShaderOverlay serverOverlay = ShaderOverlay.forPackFormat(target.packFormat());
        boolean serverShadersInOverlay = keepsServerShadersInOverlay(target, serverOverlay, skipBaseShaders);

        if (!serverShadersInOverlay) {
            generateTextShadersForTarget(target, features, "");
        }

        // Skip overlay emission entirely when the server's pack format does not
        // belong to any ShaderOverlay bucket (pre-1.20.2, format < 18) and the
        // caller did not explicitly opt into multi-version overlay output via
        // minOverlayPackFormat. Without this guard, BASE_ONLY mode on a legacy
        // server would emit 1.20.2+/1.21+ overlay shader trees and feed them to
        // updatePackMcmetaOverlays, marking newer format ranges as supported on
        // a pack that only contains legacy base assets.
        if (serverOverlay == null && minOverlayPackFormat <= 0) {
            return;
        }

        for (ShaderOverlay overlay : ShaderOverlay.values()) {
            if (overlay.minFormat() < minOverlayPackFormat) continue;
            if (overlay == serverOverlay && !serverShadersInOverlay) continue;
            TextShaderTarget overlayTarget = TextShaderTarget.forVersion(overlay.representativeVersion());
            generateTextShadersForTarget(overlayTarget, features, overlay.directory() + "/");
            generatedOverlays.add(overlay);
        }

        if (!generatedOverlays.isEmpty() && Settings.DEBUG.toBool()) {
            String message = "Generated shader overlays for " + generatedOverlays.size() + " format groups";
            if (serverOverlay != null && !serverShadersInOverlay) {
                message += " (" + serverOverlay.directory() + " is the base)";
            } else if (serverOverlay != null) {
                message += " (" + serverOverlay.directory() + " included as overlay)";
            }
            Logs.logSuccess(message);
        }
    }

    /**
     * 26.2 renamed the text shaders to core/text. Older clients' overlays only replace rendertype_text.*,
     * so base core/text files would still reach them, and their shader manager rejects the whole pack
     * over 26.x-only imports such as sample_lightmap.glsl. Those servers keep their shaders in their own overlay.
     */
    static boolean keepsServerShadersInOverlay(TextShaderTarget target, ShaderOverlay serverOverlay, boolean skipBaseShaders) {
        return skipBaseShaders || (serverOverlay != null && target.usesUnifiedTextShader());
    }

    private void generateTextShadersForTarget(TextShaderTarget target, TextShaderFeatures features, String pathPrefix) {
        String shaderPath = pathPrefix + "assets/minecraft/shaders/core";

        if (target.usesUnifiedTextShader()) {
            writeGeneratedCoreShader(shaderPath, "text.vsh", target.usesShaderC()
                    ? getAnimationVertexShaderC(target, features) : getAnimationVertexShader26_2(target, features));
            writeGeneratedCoreShader(shaderPath, "text.fsh", target.usesShaderC()
                    ? getAnimationFragmentShaderC(target) : getAnimationFragmentShader26_2(target));
            deleteLegacyTextShaderVariants(shaderPath);

            if (Settings.DEBUG.toBool()) {
                Logs.logSuccess("Text shaders for <blue>" + target.displayName() + "</blue> were generated for shader <blue>" + getShaderVersion(target) + "</blue>" + (pathPrefix.isEmpty() ? "" : " as an overlay") + ".");
            }
            return;
        }

        // 1.21.x still expects explicit shader json files in packs.
        // 26.1.x moved to generated pipeline metadata and should not be overridden.
        boolean shouldWriteJson = !target.isAtLeast("26");

        writeLegacyTextShaderVariant(shaderPath, "rendertype_text", target, features, false, false, shouldWriteJson);
        writeLegacyTextShaderVariant(shaderPath, "rendertype_text_see_through", target, features, true, false,
                shouldWriteJson);
        writeLegacyTextShaderVariant(shaderPath, "rendertype_text_intensity", target, features, false, true,
                shouldWriteJson);
        writeLegacyTextShaderVariant(shaderPath, "rendertype_text_intensity_see_through", target, features, true, true,
                shouldWriteJson);

        if (Settings.DEBUG.toBool()) {
            Logs.logSuccess("Text shaders for <blue>" + target.displayName() + "</blue> were generated for shader <blue>" + getShaderVersion(target) + "</blue>" + (pathPrefix.isEmpty() ? "" : " as an overlay") + ".");
        }
    }

    private void writeLegacyTextShaderVariant(String shaderPath, String shaderName, TextShaderTarget target,
            TextShaderFeatures features, boolean seeThrough, boolean intensity, boolean shouldWriteJson) {
        writeGeneratedCoreShader(shaderPath, shaderName + ".vsh",
                getAnimationVertexShader(target, features, seeThrough));
        writeGeneratedCoreShader(shaderPath, shaderName + ".fsh",
                getAnimationFragmentShader(target, seeThrough, intensity));

        if (shouldWriteJson) {
            writeGeneratedCoreShader(shaderPath, shaderName + ".json",
                    getAnimationShaderJson(target, shaderName, seeThrough));
        } else {
            ResourcePack.deleteFileFromVirtualAndDisk(shaderPath, shaderName + ".json");
        }
    }

    private void deleteLegacyTextShaderVariants(String shaderPath) {
        for (String shaderName : List.of(
                "rendertype_text", "rendertype_text_see_through",
                "rendertype_text_intensity", "rendertype_text_intensity_see_through",
                "rendertype_text_background", "rendertype_text_background_see_through")) {
            ResourcePack.deleteFileFromVirtualAndDisk(shaderPath, shaderName + ".json");
            ResourcePack.deleteFileFromVirtualAndDisk(shaderPath, shaderName + ".vsh");
            ResourcePack.deleteFileFromVirtualAndDisk(shaderPath, shaderName + ".fsh");
        }
    }

    private void writeGeneratedCoreShader(String folder, String name, String content) {
        ResourcePack.writeStringToVirtual(folder, name, content);
        generatedCoreShaderHashes.put(ResourcePack.normalizeVirtualPath(folder, name), HashUtils.sha256(content.getBytes(StandardCharsets.UTF_8)));
    }

    private String getShaderVersion(TextShaderTarget target) {
        if (target.isAtLeast("26")) return "26";
        if (target.isAtLeast("1.21.6")) return "1.21.6";
        if (target.isAtLeast("1.21.4")) return "1.21.4";
        if (target.isAtLeast("1.21")) return "1.21";
        return "1.20";
    }

    private String getTextShaderConstants(TextShaderFeatures features) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT, "const bool ORAXEN_ANIMATED_GLYPHS = %s;\n",
                features.animatedGlyphs() ? "true" : "false"));

        appendAnimationConstants(sb, features.animatedGlyphs());

        return sb.toString();
    }

    private void appendAnimationConstants(StringBuilder sb, boolean includeAnimatedGlyphs) {
        Map<String, int[]> animationConfigs = new LinkedHashMap<>();
        if (includeAnimatedGlyphs) {
            for (AnimatedGlyph glyph : OraxenPlugin.get().getFontManager().getAnimatedGlyphs()) {
                if (!glyph.isProcessed()) continue;

                int fpsValue = Math.max(AnimatedGlyph.MIN_FPS, Math.min(AnimatedGlyph.MAX_FPS, glyph.getFps()));
                int loopBit = glyph.isLooping() ? 0 : 0x80;
                int greenChannel = loopBit | fpsValue;
                int totalFrames = Math.max(1, Math.min(AnimatedGlyph.MAX_FRAMES, glyph.getFrameCount()));
                String key = greenChannel + ":" + totalFrames;
                animationConfigs.putIfAbsent(key, new int[]{greenChannel, totalFrames});
            }
        }

        int configCount = animationConfigs.size();
        int arraySize = Math.max(1, configCount);
        sb.append(String.format(Locale.ROOT, "const int ORAXEN_ANIM_CONFIG_COUNT = %d;\n", configCount));
        sb.append("const ivec2 ORAXEN_ANIM_CONFIGS[").append(arraySize).append("] = ivec2[](\n");
        if (animationConfigs.isEmpty()) {
            sb.append("    ivec2(0, 0)\n");
        } else {
            int index = 0;
            for (int[] config : animationConfigs.values()) {
                sb.append(String.format(Locale.ROOT, "    ivec2(%d, %d)", config[0], config[1]));
                if (index < animationConfigs.size() - 1) {
                    sb.append(",");
                }
                sb.append("\n");
                index++;
            }
        }
        sb.append(");\n");
    }

    private String getVertexShaderMainBody(VertexShaderConfig config, boolean includeScoreboardHiding) {
        String scoreboardHiding = includeScoreboardHiding ? """

                        // Scoreboard number hiding
                        if (Position.z == 0.0 &&
                                gl_Position.x >= 0.95 && gl_Position.y >= -0.35 &&
                                vertexColor.g == 84.0/255.0 && vertexColor.r == 252.0/255.0 &&
                                gl_VertexID <= 4) {
                            gl_Position = ProjMat * ModelViewMat * vec4(ScreenSize + 100.0, 0.0, 0.0);
                        }""" : "";

        return """
                    void main() {
                        vec3 pos = Position;
                        gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);
%s                        texCoord0 = UV0;
                        vertexColor = %s;

                        int rInt = int(Color.r * 255.0 + 0.5);
                        int gRaw = int(Color.g * 255.0 + 0.5);
                        int bRaw = int(Color.b * 255.0 + 0.5);

                        // Check for animation color on the primary pass only.
                        //
                        // Shadow-pass colors are normal text colors divided by 4, so trying
                        // to detect animated shadow colors by RGB range causes many false
                        // positives (e.g. vanilla white text shadow 63,63,63). That makes
                        // regular text render without shadow. We intentionally only detect
                        // the primary animation marker here to keep vanilla shadows intact.
                        //
                        // A red value of 254 can occur in regular RGB gradients. To avoid
                        // treating those characters as animated glyphs, require the encoded
                        // FPS/loop and frame-count tuple to match an actually generated
                        // animated glyph, and require the frame index to be valid.
                        bool isPrimaryAnim = false;
                        if (ORAXEN_ANIMATED_GLYPHS && ORAXEN_ANIM_CONFIG_COUNT > 0 && rInt == 254) {
                            int candidateFrameIndex = bRaw & 0x0F;
                            int candidateTotalFrames = ((bRaw >> 4) & 0x0F) + 1;
                            if (candidateFrameIndex < candidateTotalFrames) {
                                for (int i = 0; i < ORAXEN_ANIM_CONFIG_COUNT; i++) {
                                    if (gRaw == ORAXEN_ANIM_CONFIGS[i].x && candidateTotalFrames == ORAXEN_ANIM_CONFIGS[i].y) {
                                        isPrimaryAnim = true;
                                        break;
                                    }
                                }
                            }
                        }

                        if (ORAXEN_ANIMATED_GLYPHS && isPrimaryAnim) {
                            int gInt = gRaw;
                            int bInt = bRaw;

                            bool loop = (gInt < 128);
                            float fps = max(1.0, float(gInt & 0x7F));
                            int frameIndex = bInt & 0x0F;
                            int totalFrames = ((bInt >> 4) & 0x0F) + 1;

                            float timeSeconds = (GameTime <= 1.0) ? (GameTime * 1200.0) : (GameTime / 20.0);
                            int rawFrame = int(floor(timeSeconds * fps));
                            int currentFrame = loop ? %s : min(rawFrame, totalFrames - 1);

                            float visible = (frameIndex == currentFrame && isPrimaryAnim) ? 1.0 : 0.0;

                            vertexColor = %s;
                        }%s
                    }
                """.formatted(
                config.fogDistanceInit.isEmpty() ? "" : "                        " + config.fogDistanceInit + "\n",
                config.vertexColorInit,
                config.moduloExpr,
                config.vertexColorAnimated,
                scoreboardHiding
        );
    }

    /**
     * Preprocessor condition for text pipelines affected by fog and lightmap. 26.4 replaced
     * the IS_GUI/IS_SEE_THROUGH defines with AFFECTED_BY_FOG_AND_LIGHT, so 26.3 shaders would
     * read lightmap inputs that 26.4's GUI and see-through pipelines do not provide.
     */
    private static String fogAndLightCondition(TextShaderTarget target) {
        return target.usesFogAndLightDefine()
                ? "defined(AFFECTED_BY_FOG_AND_LIGHT)"
                : "!defined(IS_GUI) && !defined(IS_SEE_THROUGH)";
    }

    // Match vanilla's ShaderC locations and OIT passes (26.3+). Keep the older shader
    // separate: 26.2 clients still require #moj_import and the pre-OIT interface.
    String getAnimationVertexShaderC(TextShaderTarget target, TextShaderFeatures features) {
        String lit = fogAndLightCondition(target);
        VertexShaderConfig config = new VertexShaderConfig(
                "#if " + lit + "\n                        sphericalVertexDistance = fog_spherical_distance(pos);\n                        cylindricalVertexDistance = fog_cylindrical_distance(pos);\n                        #endif",
                "oraxen_lit_text_color(Color)",
                "oraxen_lit_text_color(vec4(1.0, 1.0, 1.0, visible))",
                "(rawFrame % totalFrames)"
        );
        String header = """
                #version 330
                #extension GL_ARB_separate_shader_objects : require

                #if %1$s
                #include <minecraft:fog.glsl>
                #include <minecraft:sample_lightmap.glsl>
                #endif
                #include <minecraft:dynamictransforms.glsl>
                #include <minecraft:projection.glsl>
                #include <minecraft:globals.glsl>

                layout(location = 0) in vec3 Position;
                layout(location = 1) in vec4 Color;
                layout(location = 2) in vec2 UV0;
                #if %1$s
                layout(location = 3) in ivec2 UV2;
                uniform sampler2D Sampler2;
                layout(location = 0) out float sphericalVertexDistance;
                layout(location = 1) out float cylindricalVertexDistance;
                #endif
                layout(location = 2) out vec4 vertexColor;
                layout(location = 3) out vec2 texCoord0;
                %2$s

                vec4 oraxen_lit_text_color(vec4 color) {
                #if %1$s
                    return color * sample_lightmap(Sampler2, UV2);
                #else
                    return color;
                #endif
                }

                """.formatted(lit, getTextShaderConstants(features));
        return header + getVertexShaderMainBody(config, false);
    }

    String getAnimationFragmentShaderC(TextShaderTarget target) {
        String lit = fogAndLightCondition(target);
        return """
                #version 330
                #extension GL_ARB_separate_shader_objects : require

                #if %1$s
                #include <minecraft:fog.glsl>
                #endif
                #include <minecraft:dynamictransforms.glsl>
                #include <minecraft:oit.glsl>

                uniform sampler2D Sampler0;
                #if %1$s
                layout(location = 0) in float sphericalVertexDistance;
                layout(location = 1) in float cylindricalVertexDistance;
                #endif
                layout(location = 2) in vec4 vertexColor;
                layout(location = 3) in vec2 texCoord0;
                #ifndef OIT_ALPHA_ONLY
                layout(location = 0) out vec4 fragColor;
                #endif

                %2$s
                void main() {
                #ifdef IS_GRAYSCALE
                    vec4 texColor = texture(Sampler0, texCoord0).rrrr;
                #else
                    vec4 texColor = texture(Sampler0, texCoord0);
                #endif
                    vec4 color = texColor * vertexColor * ColorModulator;
                    if (color.a < 0.1) {
                        discard;
                    }
                #ifdef OIT_ALPHA_ONLY
                    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);
                #else
                    fragColor = calculateFinalColor(color);
                #endif
                }
                """.formatted(lit, getShaderCFinalColor(target, lit));
    }

    // 26.4 applies fog before OIT accumulation; 26.3 accumulates first and premultiplies the fog color.
    private static String getShaderCFinalColor(TextShaderTarget target, String lit) {
        String applyFog = "    color = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, "
                + "FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, fogColor);\n";
        if (target.usesFogAndLightDefine()) {
            return """
                    vec4 calculateFinalColor(vec4 color) {
                    #if %s
                        vec4 fogColor = FogColor;
                    %s#endif
                    #ifdef OIT_ACCUMULATE
                        color = sampleColorForAccumulation(color);
                    #endif
                        return color;
                    }
                    """.formatted(lit, applyFog);
        }
        return """
                vec4 calculateFinalColor(vec4 color) {
                #ifdef OIT_ACCUMULATE
                    color = sampleColorForAccumulation(color);
                #endif
                #if %s
                #ifdef OIT_ACCUMULATE
                    vec4 fogColor = vec4(FogColor.rgb * color.a, FogColor.a);
                #else
                    vec4 fogColor = FogColor;
                #endif
                %s#endif
                    return color;
                }
                """.formatted(lit, applyFog);
    }

    String getAnimationVertexShader26_2(TextShaderTarget target, TextShaderFeatures features) {
        String textShaderConstants = getTextShaderConstants(features);
        VertexShaderConfig config = new VertexShaderConfig(
                "#if !defined(IS_SEE_THROUGH) && !defined(IS_GUI)\n                        sphericalVertexDistance = fog_spherical_distance(pos);\n                        cylindricalVertexDistance = fog_cylindrical_distance(pos);\n                        #endif",
                "oraxen_lit_text_color(Color)",
                "oraxen_lit_text_color(vec4(1.0, 1.0, 1.0, visible))",
                "(rawFrame % totalFrames)"
        );

        String header = """
                #version 330

                #if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
                #moj_import <minecraft:fog.glsl>
                #endif
                #moj_import <minecraft:dynamictransforms.glsl>
                #moj_import <minecraft:projection.glsl>
                #moj_import <minecraft:sample_lightmap.glsl>
                #moj_import <minecraft:globals.glsl>

                in vec3 Position;
                in vec4 Color;
                in vec2 UV0;
                #if !defined(IS_SEE_THROUGH) && !defined(IS_GUI)
                in ivec2 UV2;
                uniform sampler2D Sampler2;
                #endif

                out float sphericalVertexDistance;
                out float cylindricalVertexDistance;
                out vec4 vertexColor;
                out vec2 texCoord0;
                %s

                vec4 oraxen_lit_text_color(vec4 color) {
                #if defined(IS_SEE_THROUGH) || defined(IS_GUI)
                    return color;
                #else
                    return color * sample_lightmap(Sampler2, UV2);
                #endif
                }

                """.formatted(textShaderConstants);
        return header + getVertexShaderMainBody(config, false);
    }

    String getAnimationFragmentShader26_2(TextShaderTarget target) {
        return """
                #version 330

                #if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
                #moj_import <minecraft:fog.glsl>
                #endif
                #moj_import <minecraft:dynamictransforms.glsl>
                #moj_import <minecraft:globals.glsl>

                uniform sampler2D Sampler0;

                in float sphericalVertexDistance;
                in float cylindricalVertexDistance;
                in vec4 vertexColor;
                in vec2 texCoord0;

                out vec4 fragColor;

                vec4 oraxen_sample_text() {
                    vec4 texel = texture(Sampler0, texCoord0);
                #ifdef IS_GRAYSCALE
                    return texel.rrrr;
                #else
                    return texel;
                #endif
                }

                void main() {
                    vec4 color = oraxen_sample_text() * vertexColor * ColorModulator;

                    if (color.a < 0.1) {
                        discard;
                    }
                #if defined(IS_SEE_THROUGH) || defined(IS_GUI)
                    fragColor = color;
                #else
                    fragColor = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
                #endif
                }
                """;
    }

    private String getAnimationVertexShader(TextShaderTarget target, TextShaderFeatures features, boolean seeThrough) {
        boolean is1_21_6Plus = target.isAtLeast("1.21.6");
        boolean is26Plus = target.isAtLeast("26");
        String textShaderConstants = getTextShaderConstants(features);

        VertexShaderConfig config = createVertexShaderConfig(target, is1_21_6Plus, is26Plus, seeThrough);
        String mainBody = getVertexShaderMainBody(config, false);

        if (is1_21_6Plus) {
            String header = seeThrough ? """
                #version 330

                #moj_import <minecraft:dynamictransforms.glsl>
                #moj_import <minecraft:projection.glsl>
                #moj_import <minecraft:globals.glsl>

                in vec3 Position;
                in vec4 Color;
                in vec2 UV0;

                out vec4 vertexColor;
                out vec2 texCoord0;
                %s

""" : (is26Plus ? """
                #version 330

                #moj_import <minecraft:fog.glsl>
                #moj_import <minecraft:dynamictransforms.glsl>
                #moj_import <minecraft:projection.glsl>
                #moj_import <minecraft:sample_lightmap.glsl>
                #moj_import <minecraft:globals.glsl>

                in vec3 Position;
                in vec4 Color;
                in vec2 UV0;
                in ivec2 UV2;

                uniform sampler2D Sampler2;

                out float sphericalVertexDistance;
                out float cylindricalVertexDistance;
                out vec4 vertexColor;
                out vec2 texCoord0;
                %s

""" : """
                #version 330

                #moj_import <minecraft:fog.glsl>
                #moj_import <minecraft:dynamictransforms.glsl>
                #moj_import <minecraft:projection.glsl>
                #moj_import <minecraft:globals.glsl>

                in vec3 Position;
                in vec4 Color;
                in vec2 UV0;
                in ivec2 UV2;

                uniform sampler2D Sampler2;

                out float sphericalVertexDistance;
                out float cylindricalVertexDistance;
                out vec4 vertexColor;
                out vec2 texCoord0;
                %s

""");
            return header.formatted(textShaderConstants) + mainBody;
        } else {
            // Pre-1.21.6: use traditional uniform declarations
            String imports = getLegacyFogImport(target);
            String header = seeThrough ? """
                #version 150

                in vec3 Position;
                in vec4 Color;
                in vec2 UV0;

                uniform mat4 ModelViewMat;
                uniform mat4 ProjMat;
                uniform float GameTime;

                out vec4 vertexColor;
                out vec2 texCoord0;
                %s

""" : """
                #version 150

                %s

                in vec3 Position;
                in vec4 Color;
                in vec2 UV0;
                in ivec2 UV2;

                uniform sampler2D Sampler2;
                uniform mat4 ModelViewMat;
                uniform mat4 ProjMat;
                uniform int FogShape;
                uniform float GameTime;

                out float vertexDistance;
                out vec4 vertexColor;
                out vec2 texCoord0;
                %s

""";
            return seeThrough
                    ? header.formatted(textShaderConstants) + mainBody
                    : header.formatted(imports, textShaderConstants) + mainBody;
        }
    }

    private String getLegacyFogImport(TextShaderTarget target) {
        return target.isAtLeast("1.21.2") ? "#moj_import <minecraft:fog.glsl>" : "#moj_import <fog.glsl>";
    }

    private VertexShaderConfig createVertexShaderConfig(TextShaderTarget target, boolean is1_21_6Plus, boolean is26Plus, boolean seeThrough) {
        if (is1_21_6Plus) {
            String litColor = is26Plus
                    ? "Color * sample_lightmap(Sampler2, UV2)"
                    : "Color * texelFetch(Sampler2, UV2 / 16, 0)";
            String animatedLitColor = is26Plus
                    ? "vec4(1.0, 1.0, 1.0, visible) * sample_lightmap(Sampler2, UV2)"
                    : "vec4(1.0, 1.0, 1.0, visible) * texelFetch(Sampler2, UV2 / 16, 0)";
            if (seeThrough) {
                return new VertexShaderConfig(
                        "",
                        "Color",
                        "vec4(1.0, 1.0, 1.0, visible)",
                        "(rawFrame % totalFrames)"
                );
            } else {
                return new VertexShaderConfig(
                        "sphericalVertexDistance = fog_spherical_distance(pos);\n                        cylindricalVertexDistance = fog_cylindrical_distance(pos);",
                        litColor,
                        animatedLitColor,
                        "(rawFrame % totalFrames)"
                );
            }
        } else {
            String fogDistance = target.isAtLeast("1.20.5")
                    ? "vertexDistance = fog_distance(pos, FogShape);"
                    : "vertexDistance = fog_distance(ModelViewMat, pos, FogShape);";
            if (seeThrough) {
                return new VertexShaderConfig(
                        "",
                        "Color",
                        "vec4(1.0, 1.0, 1.0, visible)",
                        "int(mod(float(rawFrame), float(totalFrames)))"
                );
            } else {
                return new VertexShaderConfig(
                        fogDistance,
                        "Color * texelFetch(Sampler2, UV2 / 16, 0)",
                        "vec4(1.0, 1.0, 1.0, visible) * texelFetch(Sampler2, UV2 / 16, 0)",
                        "int(mod(float(rawFrame), float(totalFrames)))"
                );
            }
        }
    }

    private String getAnimationFragmentShader(TextShaderTarget target, boolean seeThrough) {
        return getAnimationFragmentShader(target, seeThrough, false);
    }

    private String getAnimationFragmentShader(TextShaderTarget target, boolean seeThrough, boolean intensity) {
        boolean is1_21_6Plus = target.isAtLeast("1.21.6");
        String sampleExpr = intensity ? "texture(Sampler0, texCoord0).rrrr" : "texture(Sampler0, texCoord0)";

        if (is1_21_6Plus) {
            if (seeThrough) {
                return """
                    #version 330

                    #moj_import <minecraft:dynamictransforms.glsl>
                    #moj_import <minecraft:globals.glsl>

                    uniform sampler2D Sampler0;

                    in vec4 vertexColor;
                    in vec2 texCoord0;

                    out vec4 fragColor;

                    void main() {
                        vec4 color = %s * vertexColor * ColorModulator;

                        if (color.a < 0.1) {
                            discard;
                        }
                        fragColor = color;
                    }
                    """.formatted(sampleExpr);
            }

            return """
                #version 330

                #moj_import <minecraft:fog.glsl>
                #moj_import <minecraft:dynamictransforms.glsl>
                #moj_import <minecraft:globals.glsl>

                uniform sampler2D Sampler0;

                in float sphericalVertexDistance;
                in float cylindricalVertexDistance;
                in vec4 vertexColor;
                in vec2 texCoord0;

                out vec4 fragColor;

                void main() {
                    vec4 color = %s * vertexColor * ColorModulator;

                    if (color.a < 0.1) {
                        discard;
                    }
                    fragColor = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
                }
                """.formatted(sampleExpr);
        } else {
            // Pre-1.21.6: use traditional uniform declarations
            if (seeThrough) {
                return """
                    #version 150

                    uniform sampler2D Sampler0;
                    uniform vec4 ColorModulator;

                    in vec4 vertexColor;
                    in vec2 texCoord0;

                    out vec4 fragColor;

                    void main() {
                        vec4 color = %s * vertexColor * ColorModulator;

                        if (color.a < 0.1) {
                            discard;
                        }
                        fragColor = color;
                    }
                    """.formatted(sampleExpr);
            }

            String imports = getLegacyFogImport(target);

            return """
                #version 150

                %s

                uniform sampler2D Sampler0;
                uniform vec4 ColorModulator;
                uniform float FogStart;
                uniform float FogEnd;
                uniform vec4 FogColor;

                in float vertexDistance;
                in vec4 vertexColor;
                in vec2 texCoord0;

                out vec4 fragColor;

                void main() {
                    vec4 color = %s * vertexColor * ColorModulator;

                    if (color.a < 0.1) {
                        discard;
                    }
                    fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
                }
                """.formatted(imports, sampleExpr);
        }
    }

    private String build1_21ShaderJson(String shaderName, boolean seeThrough, boolean fullyQualifiedCoreRefs,
                                       boolean includeFog, boolean includeGameTime, boolean includeScreenSize) {
        String shaderRef = fullyQualifiedCoreRefs ? "minecraft:core/" + shaderName : shaderName;
        String samplers = seeThrough
                ? "{ \"name\": \"Sampler0\" }"
                : "{ \"name\": \"Sampler0\" }, { \"name\": \"Sampler2\" }";

        StringBuilder uniforms = new StringBuilder(UNIFORM_MATRIX);
        if (includeFog) uniforms.append(",\n").append(UNIFORM_FOG);
        if (includeGameTime) uniforms.append(",\n").append(UNIFORM_GAMETIME);
        if (includeScreenSize) uniforms.append(",\n").append(UNIFORM_SCREENSIZE);

        return """
            {
                "vertex": "%s",
                "fragment": "%s",
                "samplers": [ %s ],
                "uniforms": [
%s
                ]
            }
            """.formatted(shaderRef, shaderRef, samplers, uniforms.toString());
    }

    private String buildLegacyShaderJson(String shaderName, boolean hasUV2, boolean hasSampler2,
            boolean hasFog, boolean hasGameTime, boolean hasScreenSize) {
        String attributes = hasUV2
                ? "\"Position\", \"Color\", \"UV0\", \"UV2\""
                : "\"Position\", \"Color\", \"UV0\"";
        String samplers = hasSampler2
                ? "{ \"name\": \"Sampler0\" }, { \"name\": \"Sampler2\" }"
                : "{ \"name\": \"Sampler0\" }";

        StringBuilder uniforms = new StringBuilder(UNIFORM_MATRIX);
        if (hasFog) uniforms.append(",\n").append(UNIFORM_FOG);
        if (hasGameTime) uniforms.append(",\n").append(UNIFORM_GAMETIME);
        if (hasScreenSize) uniforms.append(",\n").append(UNIFORM_SCREENSIZE);

        return """
            {
                "blend": {
                    "func": "add",
                    "srcrgb": "srcalpha",
                    "dstrgb": "1-srcalpha"
                },
                "vertex": "%s",
                "fragment": "%s",
                "attributes": [ %s ],
                "samplers": [ %s ],
                "uniforms": [
%s
                ]
            }
            """.formatted(shaderName, shaderName, attributes, samplers, uniforms.toString());
    }

    private String getAnimationShaderJson(TextShaderTarget target, boolean seeThrough) {
        String shaderName = seeThrough ? "rendertype_text_see_through" : "rendertype_text";
        return getAnimationShaderJson(target, shaderName, seeThrough);
    }

    private String getAnimationShaderJson(TextShaderTarget target, String shaderName, boolean seeThrough) {
        boolean is1_21_6Plus = target.isAtLeast("1.21.6");
        boolean is1_21_4Plus = target.isAtLeast("1.21.4");

        if (is1_21_6Plus) {
            String samplers = seeThrough
                    ? "{ \"name\": \"Sampler0\" }"
                    : "{ \"name\": \"Sampler0\" }, { \"name\": \"Sampler2\" }";
            return """
                {
                    "vertex": "minecraft:core/%s",
                    "fragment": "minecraft:core/%s",
                    "samplers": [ %s ]
                }
                """.formatted(shaderName, shaderName, samplers);
        } else if (is1_21_4Plus) {
            boolean includeFog = !seeThrough;
            return build1_21ShaderJson(shaderName, seeThrough, true, includeFog, true, false);
        } else {
            return buildLegacyShaderJson(shaderName, !seeThrough, !seeThrough, !seeThrough, true, false);
        }
    }

    private String getCombinedVertexShader(TextShaderTarget target, TextShaderFeatures features) {
        boolean is1_21_6Plus = target.isAtLeast("1.21.6");
        boolean is26Plus = target.isAtLeast("26");
        String textShaderConstants = getTextShaderConstants(features);

        VertexShaderConfig config = createVertexShaderConfig(target, is1_21_6Plus, is26Plus, false);
        String mainBody = getVertexShaderMainBody(config, true);

        if (is1_21_6Plus) {
            String header = is26Plus ? """
                #version 330

                #moj_import <minecraft:fog.glsl>
                #moj_import <minecraft:dynamictransforms.glsl>
                #moj_import <minecraft:projection.glsl>
                #moj_import <minecraft:sample_lightmap.glsl>
                #moj_import <minecraft:globals.glsl>

                in vec3 Position;
                in vec4 Color;
                in vec2 UV0;
                in ivec2 UV2;

                uniform sampler2D Sampler2;
                uniform vec2 ScreenSize;

                out float sphericalVertexDistance;
                out float cylindricalVertexDistance;
                out vec4 vertexColor;
                out vec2 texCoord0;
                %s

""" : """
                #version 330

                #moj_import <minecraft:fog.glsl>
                #moj_import <minecraft:dynamictransforms.glsl>
                #moj_import <minecraft:projection.glsl>
                #moj_import <minecraft:globals.glsl>

                in vec3 Position;
                in vec4 Color;
                in vec2 UV0;
                in ivec2 UV2;

                uniform sampler2D Sampler2;
                uniform vec2 ScreenSize;

                out float sphericalVertexDistance;
                out float cylindricalVertexDistance;
                out vec4 vertexColor;
                out vec2 texCoord0;
                %s

""";
            return header.formatted(textShaderConstants) + mainBody;
        } else {
            String imports = getLegacyFogImport(target);
            String header = """
                #version 150

                %s

                in vec3 Position;
                in vec4 Color;
                in vec2 UV0;
                in ivec2 UV2;

                uniform sampler2D Sampler2;
                uniform mat4 ModelViewMat;
                uniform mat4 ProjMat;
                uniform int FogShape;
                uniform vec2 ScreenSize;
                uniform float GameTime;

                out float vertexDistance;
                out vec4 vertexColor;
                out vec2 texCoord0;
                %s

""";
            return header.formatted(imports, textShaderConstants) + mainBody;
        }
    }

    private String getCombinedShaderJson(TextShaderTarget target) {
        boolean is1_21_6Plus = target.isAtLeast("1.21.6");

        if (is1_21_6Plus) {
            return """
                {
                    "vertex": "minecraft:core/rendertype_text",
                    "fragment": "minecraft:core/rendertype_text",
                    "samplers": [ { "name": "Sampler0" }, { "name": "Sampler2" } ],
                    "uniforms": [ { "name": "ScreenSize", "type": "float", "count": 2, "values": [ 1.0, 1.0 ] } ]
                }
                """;
        } else {
            return buildLegacyShaderJson("rendertype_text", true, true, true, true, true);
        }
    }

    private String getScoreboardVsh() {
        return """
                #version 150

                in vec3 Position;
                in vec4 Color;
                in vec2 UV0;
                in ivec2 UV2;

                uniform sampler2D Sampler2;

                uniform mat4 ModelViewMat;
                uniform mat4 ProjMat;

                uniform vec2 ScreenSize;

                out float vertexDistance;
                out vec4 vertexColor;
                out vec2 texCoord0;

                void main() {
                    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

                    vertexDistance = length((ModelViewMat * vec4(Position, 1.0)).xyz);
                    vertexColor = Color * texelFetch(Sampler2, UV2 / 16, 0);
                    texCoord0 = UV0;

                	// delete sidebar numbers
                	if(	Position.z == 0.0 && // check if the depth is correct (0 for gui texts)
                			gl_Position.x >= 0.95 && gl_Position.y >= -0.35 && // check if the position matches the sidebar
                			vertexColor.r == 252.0/255.0 && vertexColor.g == 84.0/255.0 && vertexColor.b == 84.0/255.0 && // check if the color is the sidebar red color
                			gl_VertexID <= 4 // check if it's the first character of a string
                		) gl_Position = ProjMat * ModelViewMat * vec4(ScreenSize + 100.0, 0.0, 0.0); // move the vertices offscreen, idk if this is a good solution for that but vec4(0.0) doesnt do the trick for everyone
                }
                """;
    }

    private String getScoreboardJson() {
        return """
                {
                    "blend": {
                        "func": "add",
                        "srcrgb": "srcalpha",
                        "dstrgb": "1-srcalpha"
                    },
                    "vertex": "rendertype_text",
                    "fragment": "rendertype_text",
                    "attributes": [
                        "Position",
                        "Color",
                        "UV0",
                        "UV2"
                    ],
                    "samplers": [
                        { "name": "Sampler0" },
                        { "name": "Sampler2" }
                    ],
                    "uniforms": [
                        { "name": "ModelViewMat", "type": "matrix4x4", "count": 16, "values": [ 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0 ] },
                        { "name": "ProjMat", "type": "matrix4x4", "count": 16, "values": [ 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0 ] },
                        { "name": "ColorModulator", "type": "float", "count": 4, "values": [ 1.0, 1.0, 1.0, 1.0 ] },
                        { "name": "FogStart", "type": "float", "count": 1, "values": [ 0.0 ] },
                        { "name": "FogEnd", "type": "float", "count": 1, "values": [ 1.0 ] },
                        { "name": "FogColor", "type": "float", "count": 4, "values": [ 0.0, 0.0, 0.0, 0.0 ] },
                		{ "name": "ScreenSize", "type": "float", "count": 2,  "values": [ 1.0, 1.0 ] }
                    ]
                }
                """;
    }
}
