/*
 * Copyright (c) 2021, 117 <https://twitter.com/117scape>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
#include <uniforms/global.glsl>
#include <uniforms/sky.glsl>
#include <uniforms/materials.glsl>
#include <uniforms/water_types.glsl>

#include <utils/constants.glsl>
#include <utils/lights.glsl>
#include <utils/misc.glsl>

#if WATER_PASS || LEGACY_RENDERER

#if DAYLIGHT_CYCLE
    #include <utils/sky_sampling.glsl>
#endif

// Keep reflection rays above the water plane for above-surface cameras.
// Use a cancellation-resistant quadratic root for slopes facing the camera.
vec3 compressWaterReflectionNormal(vec3 n, vec3 viewDir) {
    float viewElevation = -viewDir.y;
    if (viewElevation <= 0.0 || -n.y <= 1e-6)
        return vec3(0, -1, 0);
    float towardCamera = dot(n.xz, viewDir.xz);
    float horizontalTerm = viewElevation * viewElevation * dot(n.xz, n.xz);
    float root = sqrt(towardCamera * towardCamera + horizontalTerm);
    float slopeLimit = towardCamera > 0.0 ?
        horizontalTerm / max(root + towardCamera, 1e-20) :
        max(root - towardCamera, 0.0);
    float vertical = viewElevation * -n.y;
    n.xz *= vertical / max(length(vec2(vertical, slopeLimit)), 1e-12);
    return normalizeOrFallback(n, vec3(0, -1, 0));
}

// Preserve the hazard palette and source alpha while softening disk
// highlights over ordinary foam; never increase celestial light.
float waterCelestialFoamVisibility(float foamCoverage, bool isHazardous) {
    return isHazardous ? 1.0 : mix(1.0, 0.65, clamp(foamCoverage, 0.0, 1.0));
}

vec4 sampleWater(int waterTypeIndex, vec3 viewDir) {
    WaterType waterType = getWaterType(waterTypeIndex);

    vec2 anchorUv1 = worldUvs(3).yx;
    vec2 anchorUv2 = worldUvs(5);
    vec2 anchorUv3 = worldUvs(7);
    vec2 uv1 = anchorUv1 - animationFrame(28 * waterType.duration);
    vec2 uv2 = anchorUv2 + animationFrame(24 * waterType.duration);
    vec2 uv3 = anchorUv3 + animationFrame(21 * waterType.duration);
    vec2 uvFoam = IN.uv;

    vec2 flowMapUv = worldUvs(15) + animationFrame(50 * waterType.duration);
    float flowMapStrength = 0.025;

    vec2 uvFlow = texture(textureArray, vec3(flowMapUv, MAT_WATER_FLOW_MAP.colorMap)).xy;
    uv1 += uvFlow * flowMapStrength;
    uv2 += uvFlow * flowMapStrength;
    uv3 += uvFlow * flowMapStrength;
    uvFoam += uvFlow * flowMapStrength;

    // get diffuse textures
    vec3 n1 = linearToSrgb(texture(textureArray, vec3(uv1, waterType.normalMap)).xyz);
    vec3 n2 = linearToSrgb(texture(textureArray, vec3(uv2, waterType.normalMap)).xyz);
    vec3 n3 = linearToSrgb(texture(textureArray, vec3(uv3, waterType.normalMap)).xyz);

    // normals
    n1 = -vec3((n1.x * 2 - 1) * waterType.normalStrength, n1.z, (n1.y * 2 - 1) * waterType.normalStrength);
    n2 = -vec3((n2.x * 2 - 1) * waterType.normalStrength, n2.z, (n2.y * 2 - 1) * waterType.normalStrength);
    n3 = -vec3((n3.x * 2 - 1) * waterType.normalStrength, n3.z, (n3.y * 2 - 1) * waterType.normalStrength);
    vec3 normals = normalizeOrFallback(n1 + n2 + n3, vec3(0, -1, 0));

    float lightDotNormals = dot(normals, uboGlobal.lightDir);
    float downDotNormals = -normals.y;
    float viewDotNormals = dot(viewDir, normals);

    vec3 distortion = mat3(uboGlobal.invLightProjectionMatrix) * vec3(uvFlow * .0015, 0);
    vec3 lightAxis = uboGlobal.invLightProjectionMatrix[2].xyz;
    vec2 surfaceDistortion = vec2(0);
    if (abs(lightAxis.y) > .001 * length(lightAxis))
        surfaceDistortion = distortion.xz - lightAxis.xz * (distortion.y / lightAxis.y);
    vec3 shadowReceiver = IN.position + vec3(surfaceDistortion.x, 0, surfaceDistortion.y);
    float shadow = sampleShadowMap(shadowReceiver, vec3(0, -1, 0), false, false, true);
    float inverseShadow = 1 - shadow;

    vec3 vSpecularStrength = vec3(waterType.specularStrength);
    vec3 vSpecularGloss = vec3(waterType.specularGloss);
    float combinedSpecularStrength = waterType.specularStrength;

    // calculate lighting

    // ambient light
    vec3 ambientLightOut = uboGlobal.ambientColor * uboGlobal.ambientStrength;

    // directional light
    vec3 dirLightColor = uboGlobal.lightColor * uboGlobal.lightStrength;
    vec3 unshadowedLightOut = max(lightDotNormals, 0.0) * dirLightColor;

    // apply shadows
    dirLightColor *= inverseShadow;

    vec3 lightColor = dirLightColor;
    vec3 lightOut = max(lightDotNormals, 0.0) * lightColor;

    // directional light specular
    vec3 lightSpecularOut = vec3(0);
    #if WATER_SPECULAR_REFLECTIONS
        #if DAYLIGHT_CYCLE
        if (!uboSky.enabled)
        #endif
            lightSpecularOut = lightColor * specular(fTexBlend, viewDir, reflect(-uboGlobal.lightDir, normals), vSpecularGloss, vSpecularStrength);
    #endif

    // point lights
    vec3 pointLightsOut = vec3(0);
    vec3 pointLightsSpecularOut = vec3(0);
    calculateLighting(IN.position, normals, viewDir, fTexBlend, vSpecularGloss, vSpecularStrength,
        0.0, false, pointLightsOut, pointLightsSpecularOut);

    // Apply a restrained Schlick-style view-angle response to direct water highlights.
    // Face-on highlights remain present; grazing angles retain stronger reflections.
    float fresnel = 1.0 - clamp(abs(viewDotNormals), 0.0, 1.0);
    float schlickReflection = fresnel * fresnel * fresnel * fresnel * fresnel;
    float waterViewFresnel = schlickReflection;
    float waterSpecularViewFactor = mix(0.65, 1.0, waterViewFresnel);
    lightSpecularOut *= waterSpecularViewFactor;
    pointLightsSpecularOut *= waterSpecularViewFactor;

    // sky light
    vec3 skyLightColor = uboGlobal.fogColor;
    float skyLightStrength = 0.5;
    float skyDotNormals = downDotNormals;
    vec3 skyLightOut = max(skyDotNormals, 0.0) * skyLightColor * skyLightStrength;


    // lightning
    vec3 lightningColor = vec3(1.0, 1.0, 1.0);
    float lightningStrength = uboGlobal.lightningBrightness;
    float lightningDotNormals = downDotNormals;
    vec3 lightningOut = max(lightningDotNormals, 0.0) * lightningColor * lightningStrength;


    // underglow
    vec3 underglowOut = uboGlobal.underglowColor * max(normals.y, 0) * uboGlobal.underglowStrength;


    // Fresnel reflection starts from the water type's authored opacity, keeping
    // shallow, swamp, and other configured water surfaces distinct at head-on angles.
    float baseOpacity = clamp(waterType.baseOpacity, 0.0, 1.0);
    float finalFresnel = clamp(mix(baseOpacity, 1.0, schlickReflection * 1.2), 0.0, 1.0);
    vec3 surfaceColor = vec3(0);
    #if DAYLIGHT_CYCLE && WATER_SPECULAR_REFLECTIONS
    vec3 celestialReflection = vec3(0);
    float celestialFoamVisibility = 1.0;
    #endif
    #if REDUCE_GLARE_INTENSITY
        vec3 surfaceWithoutGlare;
    #endif

    #if DAYLIGHT_CYCLE
    if (uboSky.enabled) {
        vec3 n = normals;
        n.y *= 0.16;
        n = compressWaterReflectionNormal(n, viewDir);
        vec3 skyNormal = normalizeOrFallback(normals * vec3(0.2, 1, 0.2), vec3(0, -1, 0));
        // Guard the background ray too, except for the specially authored
        // hazardous sailing-water palette, whose reflection contrast is retained.
        if (viewDir.y < 0.0 && waterType.fresnelAmount != 0.86)
            skyNormal = compressWaterReflectionNormal(skyNormal, viewDir);
        vec3 skyViewDir = reflect(-viewDir, skyNormal);
        vec3 diskViewDir = reflect(-viewDir, n);
        // Reduce only nebula emission to suit the deliberately strong legacy reflection.
        const float nebulaReflectionStrength = .25f;
        SkySample sky = sampleSky(
            skyViewDir,
            diskViewDir,
            false,
            false,
            n,
            0.07,
            nebulaReflectionStrength,
            WATER_SPECULAR_REFLECTIONS != 0,
            0
        );

        #if !DECOUPLE_WATER_FROM_SKY_COLOR
            surfaceColor = linearToSrgb(sky.background * finalFresnel);
            #if REDUCE_GLARE_INTENSITY
                surfaceWithoutGlare = linearToSrgb(max(sky.background - sky.glare, vec3(0.0)) * finalFresnel);
            #endif
        #endif

        #if WATER_SPECULAR_REFLECTIONS
            // Only the active source has a shadow map. Do not shadow the other disk
            // with unrelated geometry projected along the active light's direction.
            vec3 sunDir = uboSky.sunDir * vec3(1, -1, 1);
            vec3 moonDir = uboSky.moonDir * vec3(1, -1, 1);
            bool moonOwnsShadowMap = dot(uboGlobal.lightDir, moonDir) > dot(uboGlobal.lightDir, sunDir);
            vec3 shadowedReflection = moonOwnsShadowMap ?
                sky.moon * uboSky.moonReflectionVisibility * uboSky.moonShadowVisibility : sky.sun;
            float reflectionShadow = 0.0;
            if (any(greaterThan(shadowedReflection, vec3(0.0))))
                reflectionShadow = sampleShadowMap(shadowReceiver, vec3(0, -1, 0), false, false, false);
            celestialReflection =
                sky.sun * (moonOwnsShadowMap ? 1.0 : 1.0 - reflectionShadow) +
                sky.moon * uboSky.moonReflectionVisibility *
                    (moonOwnsShadowMap ? 1.0 - reflectionShadow * uboSky.moonShadowVisibility : 1.0);
        #endif
    }
    #if !DECOUPLE_WATER_FROM_SKY_COLOR
        // When not decoupling the water color, only run the old calculation when the sky is disabled
        else
    #endif
    #endif // DAYLIGHT_CYCLE
    if (finalFresnel < 0.5) {
        surfaceColor = mix(uboGlobal.waterColorDark, uboGlobal.waterColorMid, finalFresnel * 2);
    } else {
        surfaceColor = mix(uboGlobal.waterColorMid, uboGlobal.waterColorLight, (finalFresnel - 0.5) * 2);
    }

    #if REDUCE_GLARE_INTENSITY
        #if DAYLIGHT_CYCLE && !DECOUPLE_WATER_FROM_SKY_COLOR
        if (!uboSky.enabled)
        #endif
            surfaceWithoutGlare = surfaceColor;
        vec4 waterWithoutGlare;
    #endif

    vec4 water;
    float shoreLineMask = 1 - dot(fTexBlend, (fAlphaBiasHsl & 127) / 127.f);
    // Smooth the bounded shoreline mask, then bound the cubic's input.
    // GLSL pow is undefined for negative bases, even with an integer exponent;
    // multiplying a non-negative base preserves the intended clamped cubic.
    float foamAmount = smoothstep(0.0, 0.8, clamp(shoreLineMask, 0.0, 0.8)) * 0.8;
    // The cubic actually starts at foamAmount = 0.3, not at mask = 0.
    // Fade the inside of that contour by one bounded pixel footprint;
    // never extend the authored foam coverage into open water.
    float shorelineWidth = clamp(fwidth(foamAmount), 1e-4, 0.05);
    float shorelineCoverage = smoothstep(0.0, shorelineWidth, foamAmount - 0.3);
    float foamCurve = max(1.0 - (1.0 - foamAmount) / 0.7, 0.0);
    foamAmount = clamp(foamCurve * foamCurve * foamCurve, 0.0, 1.0) * waterType.hasFoam;
    foamAmount *= shorelineCoverage;
    float opacityFresnel = max(finalFresnel, 1.0 - clamp(-viewDir.y, 0.0, 1.0));

    // Modern water-pass derivatives are evaluated before the per-fragment
    // branch; zero foam coverage cannot affect the composite or opacity.
    #if LEGACY_RENDERER
        float foamMask = texture(textureArray, vec3(uvFoam, MAT_WATER_FOAM.colorMap)).r;
    #else
        vec2 foamDx = dFdx(uvFoam);
        vec2 foamDy = dFdy(uvFoam);
        float foamMask = 0.0;
        if (foamAmount > 0.0)
            foamMask = textureGrad(textureArray, vec3(uvFoam, MAT_WATER_FOAM.colorMap), foamDx, foamDy).r;
    #endif

    #if REDUCE_GLARE_INTENSITY
    // With glare reduction enabled, first evaluate the glare-free baseline, then the normal water.
    for (int pass = 0; pass <= REDUCE_GLARE_INTENSITY; pass++)
    #endif
    {
        vec3 surface = surfaceColor;
        vec3 directionalSpecular = lightSpecularOut;
        #if REDUCE_GLARE_INTENSITY
            if (pass == 0) {
                surface = surfaceWithoutGlare;
                directionalSpecular = vec3(0.0);
            }
        #endif

        vec3 surfaceColorOut = surface * max(combinedSpecularStrength, 0.2);


        // apply lighting
        vec3 compositeLight =
            ambientLightOut + lightOut + directionalSpecular + skyLightOut + lightningOut +
            underglowOut + pointLightsOut + pointLightsSpecularOut + surfaceColorOut;

        vec3 baseColor = waterType.surfaceColor * compositeLight;

        // Hacks to improve visibility between different sailing water types, based on unshadowed luminance
        bool isHazardous = waterType.fresnelAmount == 0.86;
        float fresnelAmount = isHazardous ? 0.85 : waterType.fresnelAmount;
        baseColor = mix(baseColor, surface, fresnelAmount);
        if (isHazardous) {
            vec3 unshadowedBaseColor = waterType.surfaceColor *
                (ambientLightOut + unshadowedLightOut + skyLightOut + underglowOut);
            float waterLuminance = linearSrgbLuminance(srgbToLinear(max(unshadowedBaseColor, vec3(0))));
            float skyLuminance = linearSrgbLuminance(srgbToLinear(max(surface, vec3(0))));
            float reflectionDominance = skyLuminance / max(waterLuminance, 1e-6);
            float reflectionAmount = mix(fresnelAmount, fresnelAmount * 0.65, smoothstep(1.0, 4.0, reflectionDominance));
            baseColor += (fresnelAmount - reflectionAmount) * (unshadowedBaseColor - surface);
        }
        if (fresnelAmount == 0.85)
            baseColor *= .75f; // Sailing hack

        vec3 foamColor = waterType.foamColor * foamMask * compositeLight;
        float litFoamAmount = clamp(foamAmount * foamColor.r, 0.0, 1.0);
        baseColor = mix(baseColor, foamColor, litFoamAmount);
        vec3 specularComposite = mix(directionalSpecular, vec3(0.0), litFoamAmount);
        #if DAYLIGHT_CYCLE && WATER_SPECULAR_REFLECTIONS
            celestialFoamVisibility = waterCelestialFoamVisibility(litFoamAmount, isHazardous);
        #endif
        // Foam interrupts the continuous reflecting surface. Apply its existing
        // coverage to the additive highlights, without changing water opacity.
        baseColor += pointLightsSpecularOut * (1.0 - litFoamAmount) + specularComposite / 3;

        // The same bounded alpha is used for both blending and flat-water color.
        // HDR highlights must not extrapolate the authored depth/surface tint.
        float alpha = clamp(max(baseOpacity, max(litFoamAmount, max(opacityFresnel,
            length(specularComposite / 3)))), 0.0, 1.0);

        if (waterType.isFlat) {
            baseColor = mix(waterType.depthColor, baseColor, alpha);
            alpha = 1;
        }

        water = vec4(baseColor, alpha);
        #if REDUCE_GLARE_INTENSITY
            if (pass == 0)
                waterWithoutGlare = water;
        #endif
    }

    #if DAYLIGHT_CYCLE && WATER_SPECULAR_REFLECTIONS
        if (uboSky.enabled) {
            float reflectionLuminance = linearSrgbLuminance(celestialReflection);
            if (reflectionLuminance > 0.0) {
                celestialReflection *= 4.4 * celestialFoamVisibility; // Keep the original disk scale and attenuate foam-covered light.
                // Approximate the reflection's dominance over at most 18% linear-gray
                // underwater light. Bright HDR highlights approach opaque before source-alpha
                // blending; this is an artistic approximation to the actual sRGB composite.
                float reflectionOpacity = reflectionLuminance / (reflectionLuminance + 0.18);
                water.a = mix(water.a, 1.0, reflectionOpacity);
                // Reconstruct approximate linear light, add the shadowed reflection, then tonemap them together.
                vec3 light = inverse_tonemap_hue_preserving(srgbToLinear(water.rgb));
                light += celestialReflection;
                light = tonemap_hue_preserving(light);
                light = softClipColor(light);
                light = linearToSrgb(light);
                water.rgb = light;
            }
        }
    #endif

    #if REDUCE_GLARE_INTENSITY
        water.rgb = linearToSrgb(reduceGlare(srgbToLinear(water.rgb), srgbToLinear(waterWithoutGlare.rgb)));
        // Undo the reflection's opacity boost as it is suppressed, too.
        water.a = mix(waterWithoutGlare.a, water.a, clamp(uboGlobal.glareIntensity, 0.0, 1.0));
    #endif
    return water;
}

#endif // WATER_PASS || LEGACY_RENDERER

void sampleUnderwater(inout vec3 outputColor, WaterType waterType, float depth, float lightDotNormals, float lightVisibility, vec2 worldUvDx, vec2 worldUvDy) {
    // underwater terrain
    float lowestColorLevel = 500;
    float midColorLevel = 150;

    float boundedDepth = max(depth, 0.0);
    if (boundedDepth < midColorLevel) {
        float shallowDepthBlend = smoothstep(0.0, midColorLevel, boundedDepth);
        // A small optical-depth correction darkens the transition without
        // changing the surface or authored mid-depth color, or exposing terrain.
        float absorption = shallowDepthBlend + 0.25 * shallowDepthBlend * (1.0 - shallowDepthBlend);
        outputColor *= mix(vec3(1), clamp(waterType.depthColor, 0.0, 1.0), absorption);
    } else if (boundedDepth < lowestColorLevel) {
        float deepDepthBlend = smoothstep(midColorLevel, lowestColorLevel, boundedDepth);
        outputColor *= mix(clamp(waterType.depthColor, 0.0, 1.0), vec3(0), deepDepthBlend);
    } else {
        outputColor = vec3(0);
        return; // Fully absorbed terrain cannot receive visible caustics.
    }

    if (uboGlobal.underwaterCaustics) {
        float causticsLight = causticsIncidence(lightDotNormals);
        // A shadowed receiver cannot gain projected sunlight from caustics.
        causticsLight *= clamp(lightVisibility, 0.0, 1.0);
        if (causticsLight <= 0.0 || uboGlobal.lightStrength <= 0.0 ||
            uboGlobal.underwaterCausticsStrength <= 0.0)
            return;
        const float scale = 1.75;
        const float maxCausticsDepth = 128 * 4;

        vec2 causticsUv = worldUvs(scale);

        float depthMultiplier = 1.0 - smoothstep(0.0, maxCausticsDepth, boundedDepth);

        causticsUv *= .75;

        const ivec2 direction = ivec2(1, -2);
        vec2 flow1 = causticsUv + animationFrame(17) * direction;
        vec2 flow2 = causticsUv * 1.5 + animationFrame(23) * -direction;
        // The gradient is derived before divergent scene branches. Both
        // animated layers retain their own appropriate texture footprint.
        vec2 causticsDx = worldUvDx * (.75 / scale);
        vec2 causticsDy = worldUvDy * (.75 / scale);
        vec3 caustics = sampleCausticsGrad(flow1, flow2, .005, causticsDx, causticsDy, 1.5);

        vec3 causticsColor = uboGlobal.underwaterCausticsColor * uboGlobal.underwaterCausticsStrength;
        outputColor.rgb *= 1 + caustics * causticsColor * depthMultiplier * causticsLight * uboGlobal.lightStrength;
    }
}
