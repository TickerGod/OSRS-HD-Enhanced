#pragma once

#include <uniforms/global.glsl>
#include <uniforms/lights.glsl>

#include <utils/constants.glsl>
#include <utils/specular.glsl>

float thinSheetTransmission(float incidence, float viewTowardLight, float subsurface) {
    if (subsurface <= 0.0)
        return 0.0;
    // Fade back-light transmission smoothly near the terminator to avoid hard lighting bands.
    float backlight = smoothstep(0.0, 0.35, -incidence);
    float viewFactor = clamp(viewTowardLight, 0.0, 1.0);
    float materialTransmission = clamp(subsurface, 0.0, 1.0);
    return clamp(backlight * materialTransmission * 1.5 * viewFactor, 0.0, 1.0);
}

#if DYNAMIC_LIGHTS
void calculateLight(
    int lightIdx, vec3 position, vec3 normals, vec3 viewDir,
    vec3 texBlend, vec3 specularGloss, vec3 specularStrength, float subsurface, bool terrain,
    inout vec3 pointLightsOut, inout vec3 pointLightsSpecularOut
) {
    PointLight light = uboLights.PointLightArray[lightIdx];
    vec3 lightToFrag = light.position.xyz - position;
    float distanceSquared = dot(lightToFrag, lightToFrag);
    float radiusSquared = light.position.w;
    if (radiusSquared > 0.0 && distanceSquared < radiusSquared) {
        float attenuation = 1 - sqrt(clamp(distanceSquared / radiusSquared, 0.0, 1.0));
        attenuation *= attenuation;

        vec3 pointLightColor = light.color.rgb * attenuation;
        // The light center has no defined incident direction. Fade directional
        // terms over a tiny sub-unit neighborhood instead of creating NaNs.
        vec3 pointLightDir = lightToFrag * inversesqrt(max(distanceSquared, 1e-6));

        float pointLightDotNormals = dot(normals, pointLightDir);
        pointLightsOut += pointLightColor * max(pointLightDotNormals, 0.0);
        if (subsurface > 0.0)
            pointLightsOut += pointLightColor * thinSheetTransmission(
                pointLightDotNormals, dot(-pointLightDir, viewDir), subsurface);

        vec3 pointLightReflectDir = reflect(-pointLightDir, normals);
        float directionValidity = smoothstep(0.0, 1e-6, distanceSquared);
        if (terrain)
            directionValidity *= terrainSpecularVisibility(pointLightDotNormals);
        pointLightsSpecularOut += pointLightColor * directionValidity *
            specular(texBlend, viewDir, pointLightReflectDir, specularGloss, specularStrength);
    }
}

void calculateLighting(
    vec3 position, vec3 normals, vec3 viewDir,
    vec3 texBlend, vec3 specularGloss, vec3 specularStrength, float subsurface, bool terrain,
    inout vec3 pointLightsOut, inout vec3 pointLightsSpecularOut
) {
    #if TILED_LIGHTING
        ivec2 tileXY = ivec2(gl_FragCoord.xy / uboGlobal.sceneResolution * uboGlobal.tiledLightingResolution);

        for (int tileLayer = 0; tileLayer < TILED_LIGHTING_LAYER_COUNT; tileLayer++) {
            uvec4 tileLayerData = texelFetch(tiledLightingArray, ivec3(tileXY, tileLayer), 0);
            ivec2 unpackedData = ivec2(0);

            #define PROCESS_TILED_LIGHT_COMPONENT(c)                           \
                if (tileLayerData[c] <= 0u)                                    \
                    break;                                                     \
                unpackedData = decodePackedLight(tileLayerData[c]);            \
                                                                               \
                if (unpackedData[0] >= 0)                                      \
                    calculateLight(unpackedData[0],                            \
                        position, normals, viewDir,                            \
                        texBlend, specularGloss, specularStrength, subsurface, terrain, \
                        pointLightsOut, pointLightsSpecularOut);               \
                                                                               \
                if (unpackedData[1] >= 0)                                      \
                    calculateLight(unpackedData[1],                            \
                        position, normals, viewDir,                            \
                        texBlend, specularGloss, specularStrength, subsurface, terrain, \
                        pointLightsOut, pointLightsSpecularOut);

            PROCESS_TILED_LIGHT_COMPONENT(0);
            PROCESS_TILED_LIGHT_COMPONENT(1);
            PROCESS_TILED_LIGHT_COMPONENT(2);
            PROCESS_TILED_LIGHT_COMPONENT(3);
        }
    #else
        for (int lightIdx = 0; lightIdx < uboGlobal.pointLightsCount; lightIdx++)
            calculateLight(lightIdx, position, normals, viewDir,
                texBlend, specularGloss, specularStrength, subsurface, terrain,
                pointLightsOut, pointLightsSpecularOut);
    #endif
}
#else
#define calculateLighting(position, normals, viewDir, texBlend, specularGloss, specularStrength, subsurface, terrain, pointLightsOut, pointLightsSpecularOut)
#endif
