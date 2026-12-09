package io.th0rgal.oraxen.pack.generation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TextShaderGeneratorTest {

    private final TextShaderGenerator generator = new TextShaderGenerator();

    @Test
    void shaderCVertexUsesVanillaLocationsAndSharedAnimationLogic() {
        String shader = generator.getAnimationVertexShaderC(TextShaderTarget.forVersion("26.3"),
                new TextShaderGenerator.TextShaderFeatures(false));

        assertTrue(shader.contains("#extension GL_ARB_separate_shader_objects : require"));
        assertTrue(shader.contains("#include <minecraft:globals.glsl>"));
        assertFalse(shader.contains("#moj_import"));
        assertTrue(shader.contains("layout(location = 0) in vec3 Position;"));
        assertTrue(shader.contains("layout(location = 3) in ivec2 UV2;"));
        assertTrue(shader.contains("layout(location = 2) out vec4 vertexColor;"));
        assertTrue(shader.contains("layout(location = 3) out vec2 texCoord0;"));
        assertTrue(shader.contains("sample_lightmap(Sampler2, UV2)"));
        assertTrue(shader.contains("#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)"));
        assertFalse(shader.contains("AFFECTED_BY_FOG_AND_LIGHT"));
        assertTrue(shader.contains("int currentFrame = loop ? (rawFrame % totalFrames)"));
        assertTrue(shader.contains("oraxen_lit_text_color(vec4(1.0, 1.0, 1.0, visible))"));
    }

    @Test
    void shaderCFragmentPreservesVanillaTransparencyAndGrayscalePasses() {
        String shader = generator.getAnimationFragmentShaderC(TextShaderTarget.forVersion("26.3"));

        assertFalse(shader.contains("#moj_import"));
        assertTrue(shader.contains("#include <minecraft:oit.glsl>"));
        assertTrue(shader.contains("layout(location = 2) in vec4 vertexColor;"));
        assertTrue(shader.contains("layout(location = 3) in vec2 texCoord0;"));
        assertTrue(shader.contains("#ifndef OIT_ALPHA_ONLY\nlayout(location = 0) out vec4 fragColor;"));
        assertTrue(shader.contains("executeAlphaOnlyPhase(gl_FragCoord.z, color.a)"));
        assertTrue(shader.contains("sampleColorForAccumulation(color)"));
        assertTrue(shader.contains("vec4(FogColor.rgb * color.a, FogColor.a)"));
        assertTrue(shader.contains("#ifdef IS_GRAYSCALE"));
        assertTrue(shader.contains("texture(Sampler0, texCoord0).rrrr"));
        assertTrue(shader.contains("if (color.a < 0.1)"));
    }

    @Test
    void shaderC26_4UsesFogAndLightDefine() {
        TextShaderTarget target = TextShaderTarget.forVersion("26.4");
        String vertex = generator.getAnimationVertexShaderC(target, new TextShaderGenerator.TextShaderFeatures(false));
        String fragment = generator.getAnimationFragmentShaderC(target);

        for (String shader : new String[]{vertex, fragment}) {
            assertTrue(shader.contains("#if defined(AFFECTED_BY_FOG_AND_LIGHT)\n#include <minecraft:fog.glsl>"));
            assertFalse(shader.contains("IS_GUI"));
            assertFalse(shader.contains("IS_SEE_THROUGH"));
        }
        assertTrue(vertex.contains("#if defined(AFFECTED_BY_FOG_AND_LIGHT)\nlayout(location = 3) in ivec2 UV2;"));
        assertFalse(fragment.contains("FogColor.rgb * color.a"));
        assertTrue(fragment.indexOf("apply_fog(") < fragment.indexOf("sampleColorForAccumulation(color)"));
    }

    @Test
    void unifiedTextShaderGuardsFogImportsForGuiAndSeeThroughPipelines() {
        TextShaderTarget target = TextShaderTarget.forVersion("26.2");
        TextShaderGenerator.TextShaderFeatures features =
                new TextShaderGenerator.TextShaderFeatures(false);
        String guardedFogImport = """
                #if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
                #moj_import <minecraft:fog.glsl>
                #endif
                """;

        assertTrue(generator.getAnimationVertexShader26_2(target, features).contains(guardedFogImport));
        assertTrue(generator.getAnimationFragmentShader26_2(target).contains(guardedFogImport));
    }

    @Test
    void unifiedTextShaderServersKeepTheirShadersInAnOverlay() {
        for (String version : new String[]{"26.2", "26.3", "26.4"}) {
            TextShaderTarget target = TextShaderTarget.forVersion(version);
            ShaderOverlay overlay = ShaderOverlay.forPackFormat(target.packFormat());
            assertNotNull(overlay, version);
            assertTrue(TextShaderGenerator.keepsServerShadersInOverlay(target, overlay, false), version);
        }
    }

    @Test
    void scoreboardBackgroundShaderMatchesEachOverlaysGuiInterface() {
        for (ShaderOverlay overlay : new ShaderOverlay[]{ShaderOverlay.V1_20_2, ShaderOverlay.V1_21_4}) {
            String shader = TextShaderGenerator.getScoreboardBackgroundShader(overlay);
            assertTrue(shader.contains("uniform mat4 ModelViewMat;"), overlay.name());
            assertFalse(shader.contains("dynamictransforms"), overlay.name());
        }
        for (ShaderOverlay overlay : new ShaderOverlay[]{ShaderOverlay.V1_21_6, ShaderOverlay.V26, ShaderOverlay.V26_2}) {
            String shader = TextShaderGenerator.getScoreboardBackgroundShader(overlay);
            assertTrue(shader.contains("#moj_import <minecraft:dynamictransforms.glsl>"), overlay.name());
            assertFalse(shader.contains("uniform mat4"), overlay.name());
        }
        for (ShaderOverlay overlay : new ShaderOverlay[]{ShaderOverlay.V26_3, ShaderOverlay.V26_4}) {
            String shaderC = TextShaderGenerator.getScoreboardBackgroundShader(overlay);
            assertTrue(shaderC.contains("#include <minecraft:projection.glsl>"), overlay.name());
            assertFalse(shaderC.contains("#moj_import"), overlay.name());
            assertTrue(shaderC.contains("layout(location = 0) out vec4 vertexColor;"), overlay.name());
        }
    }

    @Test
    void olderServersKeepTheirShadersInTheBase() {
        for (String version : new String[]{"1.21.4", "1.21.11", "26.1.2"}) {
            TextShaderTarget target = TextShaderTarget.forVersion(version);
            ShaderOverlay overlay = ShaderOverlay.forPackFormat(target.packFormat());
            assertFalse(TextShaderGenerator.keepsServerShadersInOverlay(target, overlay, false), version);
            assertTrue(TextShaderGenerator.keepsServerShadersInOverlay(target, overlay, true), version);
        }
    }
}
