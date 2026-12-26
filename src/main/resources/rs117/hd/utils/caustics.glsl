/*
 * Copyright (c) 2022, Hooder <ahooder@protonmail.com>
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
#include <uniforms/materials.glsl>

// A grazing/back-facing surface receives little or no projected caustic
// energy. Retain Lambert incidence instead of saturating early at 0.35.
float causticsIncidence(float lightDotNormals) {
    float incidence = clamp(lightDotNormals, 0.0, 1.0);
    return incidence * smoothstep(0.02, 0.35, incidence);
}

// Explicit texture gradients permit zero-contribution fragments to skip the
// samples while respecting mip selection in neighboring active fragments.
float sampleCausticsChannelGrad(vec2 flow1, vec2 flow2, vec2 dx, vec2 dy, float flow2Scale) {
    return min(
        textureGrad(textureArray, vec3(flow1, MAT_CAUSTICS_MAP.colorMap), dx, dy).r,
        textureGrad(textureArray, vec3(flow2, MAT_CAUSTICS_MAP.colorMap), dx * flow2Scale, dy * flow2Scale).r
    );
}

vec3 sampleCausticsGrad(vec2 flow1, vec2 flow2, float aberration, vec2 dx, vec2 dy, float flow2Scale) {
    vec2 rOffset = aberration * vec2(1, 1);
    vec2 gOffset = aberration * vec2(1, -1);
    vec2 bOffset = aberration * vec2(-1, -1);
    float r = sampleCausticsChannelGrad(flow1 + rOffset, flow2 + rOffset, dx, dy, flow2Scale);
    float g = sampleCausticsChannelGrad(flow1 + gOffset, flow2 + gOffset, dx, dy, flow2Scale);
    float b = sampleCausticsChannelGrad(flow1 + bOffset, flow2 + bOffset, dx, dy, flow2Scale);
    return vec3(r, g, b);
}
