package com.example.engine.graphics

import android.opengl.GLES32
import android.util.Log

object ShaderPrograms {
  private const val TAG = "RedgovShaders"

  // =========================================================================
  // 1. ULTRA-FAST SHADER FOR "LEVE" PRESET (Mali-G52 / Galaxy A14 optimized)
  //    - mediump fragment math (2x ALU throughput on mobile GPUs)
  //    - Zero per-pixel sin() noise, zero shadow matrix multiply, zero specular pow
  //    - Supports batched static world (1 draw call) via uUseVertexColor
  // =========================================================================
  const val WORLD_FAST_VERTEX_SHADER = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aUv;
layout(location = 3) in vec3 aColor;
layout(location = 4) in vec2 aMatData; // x = materialKind, y = emissive

uniform mat4 uModel;
uniform mat4 uViewProj;
uniform vec3 uBaseColor;
uniform float uMaterialKindF;
uniform float uEmissive;
uniform int uUseVertexColor;
uniform vec3 uCameraPos;
uniform float uFogStart;
uniform float uFogEnd;

out vec3 vWorldPos;
out vec3 vNormal;
out vec3 vColor;
out float vMatKind;
out float vEmissive;
out float vFogFactor;

void main() {
    vec4 worldPos = uModel * vec4(aPos, 1.0);
    vWorldPos = worldPos.xyz;
    vNormal = normalize(mat3(uModel) * aNormal);
    if (uUseVertexColor == 1) {
        vColor = aColor;
        vMatKind = aMatData.x;
        vEmissive = aMatData.y;
    } else {
        vColor = uBaseColor;
        vMatKind = uMaterialKindF;
        vEmissive = uEmissive;
    }
    float dist = length(uCameraPos - worldPos.xyz);
    vFogFactor = clamp((dist - uFogStart) / max(uFogEnd - uFogStart, 1.0), 0.0, 1.0);
    gl_Position = uViewProj * worldPos;
}
"""

  const val WORLD_FAST_FRAGMENT_SHADER = """#version 300 es
precision mediump float;

in vec3 vWorldPos;
in vec3 vNormal;
in vec3 vColor;
in float vMatKind;
in float vEmissive;
in float vFogFactor;

uniform vec3 uSunDir;
uniform vec3 uFogColor;

out vec4 fragColor;

void main() {
    vec3 N = normalize(vNormal);
    vec3 albedo = vColor;
    float emissive = vEmissive;

    // Detalhe procedural barato: janelas com moldura, lajes, tijolo, asfalto
    if (vMatKind > 1.5 && vMatKind < 2.5 && abs(N.y) < 0.45) {
        float wy = fract(vWorldPos.y * 0.34);
        float slab = step(wy, 0.07);
        albedo *= (1.0 - slab * 0.22);
        if (vWorldPos.y > 4.2) {
            vec2 w = fract(vec2(vWorldPos.x + vWorldPos.z, vWorldPos.y * 0.8) * 0.42);
            float frameEdge = step(w.x, 0.16) + step(0.84, w.x) + step(w.y, 0.20) + step(0.82, w.y);
            if (w.x > 0.16 && w.x < 0.84 && w.y > 0.20 && w.y < 0.82) {
                float mullion = step(abs(w.x - 0.5), 0.035);
                float cellHashF = fract((floor(vWorldPos.x + vWorldPos.z) * 7.0 + floor(vWorldPos.y) * 13.0) * 0.37);
                vec3 glass = mix(vec3(0.20, 0.56, 0.78), vec3(0.98, 0.82, 0.58), step(0.82, cellHashF));
                albedo = mix(glass, albedo * 0.55, mullion);
                emissive = max(emissive, step(0.88, cellHashF) * 0.18);
            } else if (frameEdge > 0.0) {
                albedo *= 0.82;
            }
        }
    } else if (vMatKind > 0.5 && vMatKind < 1.5 && N.y > 0.9) {
        vec2 g = fract(vWorldPos.xz * 2.6);
        float grain = step(0.86, g.x * g.y);
        albedo *= (0.92 + grain * 0.16);
        vec2 patchF = fract(vWorldPos.xz * 0.11);
        albedo *= (0.94 + step(0.7, patchF.x) * step(0.7, patchF.y) * 0.08);
    } else if (vMatKind < 0.5 && abs(N.y) < 0.45) {
        float brickY = fract(vWorldPos.y * 2.2);
        float brickX = fract((vWorldPos.x + vWorldPos.z) * 1.1 + floor(vWorldPos.y * 2.2) * 0.5);
        float mortar = step(brickY, 0.08) + step(brickX, 0.05);
        albedo *= (1.0 - min(mortar, 1.0) * 0.10);
    } else if (vMatKind > 5.5 && vMatKind < 6.5 && N.y > 0.9) {
        vec2 g = fract(vWorldPos.xz * 3.1);
        albedo *= (0.90 + step(0.82, g.x) * 0.18);
    } else if (vMatKind > 6.5 && vMatKind < 7.5) {
        vec2 t = fract(vWorldPos.xz * 0.85);
        float seam = step(0.94, t.x) + step(0.94, t.y);
        albedo *= (1.0 - min(seam, 1.0) * 0.08);
        // Calcadao em ondas azul-marinho sobre areia clara (so no chao da praca/calcadas)
        if (N.y > 0.9 && vWorldPos.y < 0.30) {
            float waveBand = sin(vWorldPos.x * 1.15 + sin(vWorldPos.z * 0.65) * 1.7);
            float band = smoothstep(0.05, 0.55, waveBand);
            albedo = mix(mix(albedo, vec3(0.93, 0.89, 0.77), 0.65), vec3(0.05, 0.14, 0.32), band * 0.88);
        }
    }

    float hemi = N.y * 0.5 + 0.5;
    vec3 ambient = mix(vec3(0.62, 0.56, 0.42), vec3(0.42, 0.76, 0.92), hemi) * 0.50 * albedo;
    // Wrap lighting: volume suave em vez de face chapada (anti-2D)
    float diff = clamp((dot(N, uSunDir) + 0.45) / 1.45, 0.0, 1.0);
    diff *= diff;
    // AO falso perto do chao e em faces viradas para baixo
    float ao = mix(0.72, 1.0, clamp(vWorldPos.y / 2.2, 0.0, 1.0)) * mix(0.80, 1.0, hemi);
    vec3 lit = (ambient + diff * albedo * vec3(1.05, 0.98, 0.86)) * ao + albedo * emissive;
    // Grade viva tropical de dia claro, leve empurrao turquesa
    float luma = dot(lit, vec3(0.299, 0.587, 0.114));
    lit = mix(vec3(luma), lit, 1.22) * vec3(0.97, 1.03, 1.04);

    fragColor = vec4(mix(lit, uFogColor, vFogFactor), 1.0);
}
"""

  const val SKY_FAST_FRAGMENT_SHADER = """#version 300 es
precision mediump float;
in vec3 vDir;
uniform vec3 uSunDir;
out vec4 fragColor;
void main() {
    vec3 dir = normalize(vDir);
    float h = clamp(dir.y, 0.0, 1.0);
    vec3 sky = mix(vec3(0.84, 0.95, 0.95), vec3(0.08, 0.52, 0.86), sqrt(h));
    sky = mix(sky, vec3(0.97, 0.97, 0.89), (1.0 - h) * (1.0 - h) * 0.28);
    float sunDot = max(dot(dir, uSunDir), 0.0);
    sky += vec3(1.0, 0.97, 0.86) * (sunDot * sunDot * sunDot * sunDot * sunDot * 0.42);
    fragColor = vec4(sky, 1.0);
}
"""

  // =========================================================================
  // 2. HIGH-QUALITY SHADERS FOR "MÉDIO" & "MÁXIMO" PRESETS
  // =========================================================================
  const val WORLD_VERTEX_SHADER = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aUv;
layout(location = 3) in vec3 aColor;
layout(location = 4) in vec2 aMatData;

uniform mat4 uModel;
uniform mat4 uViewProj;
uniform mat4 uLightSpaceMatrix;
uniform vec3 uBaseColor;
uniform float uMaterialKindF;
uniform float uEmissive;
uniform int uUseVertexColor;

out vec3 vWorldPos;
out vec3 vNormal;
out vec2 vUv;
out vec4 vLightSpacePos;
out vec3 vColor;
out float vMatKind;
out float vEmissive;

void main() {
    vec4 worldPos = uModel * vec4(aPos, 1.0);
    vWorldPos = worldPos.xyz;
    vNormal = normalize(mat3(uModel) * aNormal);
    vUv = aUv;
    vLightSpacePos = uLightSpaceMatrix * worldPos;
    if (uUseVertexColor == 1) {
        vColor = aColor;
        vMatKind = aMatData.x;
        vEmissive = aMatData.y;
    } else {
        vColor = uBaseColor;
        vMatKind = uMaterialKindF;
        vEmissive = uEmissive;
    }
    gl_Position = uViewProj * worldPos;
}
"""

  const val WORLD_FRAGMENT_SHADER = """#version 300 es
precision highp float;

in vec3 vWorldPos;
in vec3 vNormal;
in vec2 vUv;
in vec4 vLightSpacePos;
in vec3 vColor;
in float vMatKind;
in float vEmissive;

uniform vec3 uCameraPos;
uniform vec3 uSunDir;
uniform vec3 uFogColor;
uniform float uFogStart;
uniform float uFogEnd;
uniform float uTime;

uniform int uUseDynamicShadows;
uniform int uUseReflections;
uniform int uEnhancedAmbient;
uniform sampler2D uShadowMap;
uniform float uShadowTexelSize;

out vec4 fragColor;

vec3 sampleProceduralSky(vec3 dir) {
    float h = clamp(dir.y, -0.2, 1.0);
    vec3 zenith = vec3(0.08, 0.52, 0.86);
    vec3 horizon = vec3(0.84, 0.95, 0.95);
    vec3 ground = vec3(0.72, 0.66, 0.52);
    vec3 sky = h >= 0.0 ? mix(horizon, zenith, pow(h, 0.65)) : mix(horizon, ground, clamp(-h * 3.0, 0.0, 1.0));
    float sunDisc = pow(max(dot(dir, normalize(uSunDir)), 0.0), 64.0);
    return sky + vec3(1.0, 0.97, 0.86) * sunDisc * 1.0;
}

float calcShadow(vec4 lightSpacePos, vec3 normal) {
    vec3 proj = lightSpacePos.xyz / lightSpacePos.w;
    proj = proj * 0.5 + 0.5;
    if (proj.z > 1.0 || proj.x < 0.0 || proj.x > 1.0 || proj.y < 0.0 || proj.y > 1.0) {
        return 0.0;
    }
    float ndotl = max(dot(normal, normalize(uSunDir)), 0.0);
    float bias = max(0.0022 * (1.0 - ndotl), 0.0006);
    float shadow = 0.0;
    vec2 offsets[4] = vec2[](
        vec2(-0.5, -0.5), vec2(0.5, -0.5),
        vec2(-0.5,  0.5), vec2(0.5,  0.5)
    );
    for (int i = 0; i < 4; i++) {
        float closestDepth = texture(uShadowMap, proj.xy + offsets[i] * uShadowTexelSize).r;
        shadow += (proj.z - bias > closestDepth) ? 1.0 : 0.0;
    }
    return shadow * 0.25;
}

void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(uCameraPos - vWorldPos);
    vec3 L = normalize(uSunDir);

    int matKind = int(vMatKind + 0.5);
    vec3 albedo = vColor;
    float roughness = 0.72;
    float emissiveBoost = vEmissive;

    if (matKind == 1) {
        float grain = fract(sin(dot(floor(vWorldPos.xz * 6.0), vec2(12.9898, 78.233))) * 43758.5453);
        float patchF = fract(sin(dot(floor(vWorldPos.xz * 0.22), vec2(39.3, 17.9))) * 24634.6);
        albedo *= (0.90 + 0.16 * grain) * (0.92 + 0.14 * patchF);
        roughness = 0.82;
    } else if (matKind == 2) {
        if (abs(N.y) < 0.45) {
            float wx = fract(vWorldPos.x * 0.42 + vWorldPos.z * 0.42);
            float wy = fract(vWorldPos.y * 0.34);
            bool inWindow = (wx > 0.18 && wx < 0.82) && (wy > 0.22 && wy < 0.78) && (vWorldPos.y > 4.2);
            if (inWindow) {
                float cellHash = fract(sin(dot(floor(vec2(vWorldPos.x + vWorldPos.z, vWorldPos.y * 0.34)), vec2(27.1, 61.7))) * 9143.2);
                vec3 glassCol = mix(vec3(0.20, 0.56, 0.78), vec3(0.98, 0.82, 0.58), step(0.82, cellHash));
                // Caixilho central + reflexo diagonal no vidro
                float mullion = step(abs(wx - 0.5), 0.03) + step(abs(wy - 0.5), 0.025);
                float streak = smoothstep(0.42, 0.5, wx + wy * 0.6) * smoothstep(0.78, 0.62, wx + wy * 0.6);
                glassCol += vec3(0.30, 0.48, 0.55) * streak * (1.0 - step(0.82, cellHash));
                albedo = mix(glassCol, albedo * 0.45, clamp(mullion, 0.0, 1.0));
                roughness = 0.12;
                emissiveBoost = max(emissiveBoost, step(0.88, cellHash) * 0.20);
            } else {
                float seam = step(0.94, wy);
                float balcony = step(wy, 0.10);
                albedo *= (1.0 - seam * 0.12 - balcony * 0.16);
            }
        }
    } else if (matKind == 3) {
        roughness = 0.18;
    } else if (matKind == 4) {
        roughness = 0.08;
        emissiveBoost = max(emissiveBoost, 0.12);
    } else if (matKind == 5) {
        float pulse = 0.90 + 0.10 * sin(uTime * 2.6);
        emissiveBoost = max(emissiveBoost, 0.95) * pulse;
        roughness = 0.25;
    } else if (matKind == 6) {
        float blade = fract(sin(dot(floor(vWorldPos.xz * 3.5), vec2(41.3, 19.7))) * 12734.1);
        float patchF = 0.5 + 0.5 * sin(vWorldPos.x * 0.45 + sin(vWorldPos.z * 0.38) * 2.0);
        albedo = mix(albedo * vec3(0.82, 0.95, 0.70), albedo * vec3(1.10, 1.08, 0.78), patchF);
        albedo *= (0.93 + 0.14 * blade);
        roughness = 0.90;
    } else if (matKind == 7) {
        vec2 tileUv = vWorldPos.xz * 0.85;
        vec2 tileFract = fract(tileUv);
        float border = step(0.94, tileFract.x) + step(0.94, tileFract.y);
        float checker = mod(floor(tileUv.x) + floor(tileUv.y), 2.0);
        albedo = albedo * (0.96 + 0.04 * checker) * (1.0 - clamp(border, 0.0, 1.0) * 0.10);
        if (N.y > 0.9 && vWorldPos.y < 0.30) {
            float waveBand = sin(vWorldPos.x * 1.15 + sin(vWorldPos.z * 0.65) * 1.7);
            float band = smoothstep(0.05, 0.55, waveBand);
            albedo = mix(mix(albedo, vec3(0.93, 0.89, 0.77), 0.65), vec3(0.05, 0.14, 0.32), band * 0.88);
        }
        roughness = 0.50;
    } else if (matKind == 8) {
        float rings = 0.5 + 0.5 * sin(vWorldPos.y * 14.0);
        albedo *= (0.86 + 0.20 * rings);
        roughness = 0.92;
    } else if (matKind == 0) {
        float stain = fract(sin(dot(floor(vec2(vWorldPos.x + vWorldPos.z, vWorldPos.y) * 1.7), vec2(23.7, 41.1))) * 17321.4);
        albedo *= (0.96 + 0.07 * stain);
        if (abs(N.y) < 0.45) {
            float brickY = fract(vWorldPos.y * 2.2);
            float brickX = fract((vWorldPos.x + vWorldPos.z) * 1.1 + floor(vWorldPos.y * 2.2) * 0.5);
            float mortar = step(brickY, 0.07) + step(brickX, 0.045);
            albedo *= (1.0 - clamp(mortar, 0.0, 1.0) * 0.12);
            roughness = 0.85;
        }
    }

    vec3 skyAmb = vec3(0.42, 0.76, 0.92);
    vec3 groundAmb = vec3(0.66, 0.58, 0.42);
    float hemi = N.y * 0.5 + 0.5;
    float ambIntensity = (uEnhancedAmbient == 1) ? 0.52 : 0.44;
    vec3 ambient = mix(groundAmb, skyAmb, hemi) * ambIntensity * albedo;

    float diff = max(dot(N, L), 0.0);
    vec3 sunColor = vec3(1.08, 1.00, 0.88) * 1.12;

    float shadow = 0.0;
    if (uUseDynamicShadows == 1 && diff > 0.01) {
        shadow = calcShadow(vLightSpacePos, N);
    }

    vec3 H = normalize(L + V);
    float shininess = mix(12.0, 96.0, 1.0 - roughness);
    float spec = pow(max(dot(N, H), 0.0), shininess) * (1.0 - roughness) * 0.65;

    vec3 reflectionTerm = vec3(0.0);
    if (uUseReflections == 1 && (matKind == 3 || matKind == 4 || matKind == 2)) {
        vec3 R = reflect(-V, N);
        float fresnel = pow(1.0 - max(dot(N, V), 0.0), 3.0);
        vec3 envCol = sampleProceduralSky(R);
        float reflWeight = (matKind == 3) ? 0.55 : (matKind == 4 ? 0.65 : 0.18);
        reflectionTerm = envCol * fresnel * reflWeight;
    }

    float rim = pow(1.0 - max(dot(N, V), 0.0), 3.0) * 0.16;
    // Verniz automotivo / vidro: fresnel forte mesmo sem reflexo ligado
    float clearcoat = (matKind == 3 || matKind == 4)
        ? pow(1.0 - max(dot(N, V), 0.0), 4.0) * 0.38
        : 0.0;
    float ao = mix(0.74, 1.0, clamp(vWorldPos.y / 2.4, 0.0, 1.0));
    vec3 litColor = (ambient + (1.0 - shadow) * (diff * albedo * sunColor + spec * sunColor)) * ao
        + reflectionTerm + vec3(0.55, 0.85, 0.95) * rim
        + vec3(0.70, 0.92, 0.98) * clearcoat;
    litColor += albedo * emissiveBoost;

    float dist = length(uCameraPos - vWorldPos);
    float fogFactor = clamp((dist - uFogStart) / max(uFogEnd - uFogStart, 1.0), 0.0, 1.0);
    vec3 finalRgb = mix(litColor, uFogColor, fogFactor);

    fragColor = vec4(finalRgb, 1.0);
}
"""

  const val SHADOW_VERTEX_SHADER = """#version 300 es
precision highp float;
layout(location = 0) in vec3 aPos;
uniform mat4 uModel;
uniform mat4 uLightSpaceMatrix;
void main() {
    gl_Position = uLightSpaceMatrix * uModel * vec4(aPos, 1.0);
}
"""

  const val SHADOW_FRAGMENT_SHADER = """#version 300 es
precision mediump float;
void main() {}
"""

  const val BLOB_VERTEX_SHADER = """#version 300 es
precision highp float;
layout(location = 0) in vec3 aPos;
layout(location = 2) in vec2 aUv;
uniform mat4 uModel;
uniform mat4 uViewProj;
out vec2 vUv;
void main() {
    vUv = aUv;
    gl_Position = uViewProj * uModel * vec4(aPos, 1.0);
}
"""

  const val BLOB_FRAGMENT_SHADER = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform float uAlpha;
out vec4 fragColor;
void main() {
    vec2 centered = vUv * 2.0 - 1.0;
    float r = length(centered);
    float mask = smoothstep(1.0, 0.15, r);
    fragColor = vec4(0.05, 0.06, 0.08, mask * uAlpha);
}
"""

  const val SIGN_VERTEX_SHADER = """#version 300 es
precision highp float;
layout(location = 0) in vec3 aPos;
layout(location = 2) in vec2 aUv;
uniform mat4 uModel;
uniform mat4 uViewProj;
out vec2 vUv;
void main() {
    vUv = aUv;
    gl_Position = uViewProj * uModel * vec4(aPos, 1.0);
}
"""

  const val SIGN_FRAGMENT_SHADER = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uSignTex;
out vec4 fragColor;
void main() {
    fragColor = texture(uSignTex, vUv);
}
"""

  const val SKY_VERTEX_SHADER = """#version 300 es
precision highp float;
layout(location = 0) in vec3 aPos;
uniform mat4 uViewProjNoTrans;
out vec3 vDir;
void main() {
    vDir = aPos;
    vec4 pos = uViewProjNoTrans * vec4(aPos, 1.0);
    gl_Position = pos.xyww;
}
"""

  const val SKY_FRAGMENT_SHADER = """#version 300 es
precision highp float;
in vec3 vDir;
uniform vec3 uSunDir;
uniform float uTime;
out vec4 fragColor;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash(i);
    float b = hash(i + vec2(1.0, 0.0));
    float c = hash(i + vec2(0.0, 1.0));
    float d = hash(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

void main() {
    vec3 dir = normalize(vDir);
    float h = clamp(dir.y, 0.0, 1.0);
    vec3 zenith = vec3(0.08, 0.52, 0.86);
    vec3 horizon = vec3(0.84, 0.95, 0.95);
    vec3 sky = mix(horizon, zenith, pow(h, 0.55));
    sky = mix(sky, vec3(0.97, 0.97, 0.89), (1.0 - h) * (1.0 - h) * 0.28);

    if (dir.y > 0.03) {
        vec2 cloudUv = dir.xz / (dir.y + 0.25) * 1.4 + vec2(uTime * 0.008, uTime * 0.003);
        float n = noise(cloudUv * 2.2) * 0.65 + noise(cloudUv * 4.5) * 0.35;
        float cloud = smoothstep(0.56, 0.80, n) * smoothstep(0.03, 0.22, dir.y);
        sky = mix(sky, vec3(1.0, 1.0, 0.99), cloud * 0.55);
    }

    float sunDot = max(dot(dir, normalize(uSunDir)), 0.0);
    sky += vec3(1.0, 0.97, 0.86) * pow(sunDot, 48.0) * 0.55;
    sky += vec3(1.0, 0.99, 0.92) * smoothstep(0.996, 0.9992, sunDot) * 1.0;

    fragColor = vec4(sky, 1.0);
}
"""

  const val POST_VERTEX_SHADER = """#version 300 es
precision highp float;
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
out vec2 vUv;
void main() {
    vUv = aUv;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

  const val POST_FRAGMENT_SHADER = """#version 300 es
precision highp float;
in vec2 vUv;

uniform sampler2D uSceneTex;
uniform sampler2D uDepthTex;
uniform vec2 uTexelSize;
uniform int uUseFxaa;
uniform int uUseSsao;
uniform int uUseBloom;
uniform int uUseVolumetric;
uniform vec2 uSunScreenPos;
uniform float uSunVisible;

out vec4 fragColor;

float linearizeDepth(float d) {
    float n = 0.25;
    float f = 220.0;
    return (2.0 * n) / (f + n - d * (f - n));
}

vec3 sampleFxaa(vec2 uv) {
    vec3 rgbNW = texture(uSceneTex, uv + vec2(-1.0, -1.0) * uTexelSize).rgb;
    vec3 rgbNE = texture(uSceneTex, uv + vec2( 1.0, -1.0) * uTexelSize).rgb;
    vec3 rgbSW = texture(uSceneTex, uv + vec2(-1.0,  1.0) * uTexelSize).rgb;
    vec3 rgbSE = texture(uSceneTex, uv + vec2( 1.0,  1.0) * uTexelSize).rgb;
    vec3 rgbM  = texture(uSceneTex, uv).rgb;

    vec3 luma = vec3(0.299, 0.587, 0.114);
    float lumaNW = dot(rgbNW, luma);
    float lumaNE = dot(rgbNE, luma);
    float lumaSW = dot(rgbSW, luma);
    float lumaSE = dot(rgbSE, luma);
    float lumaM  = dot(rgbM,  luma);

    float lumaMin = min(lumaM, min(min(lumaNW, lumaNE), min(lumaSW, lumaSE)));
    float lumaMax = max(lumaM, max(max(lumaNW, lumaNE), max(lumaSW, lumaSE)));
    if (lumaMax - lumaMin < 0.06) return rgbM;

    vec2 dir;
    dir.x = -((lumaNW + lumaNE) - (lumaSW + lumaSE));
    dir.y =  ((lumaNW + lumaSW) - (lumaNE + lumaSE));
    float dirReduce = max((lumaNW + lumaNE + lumaSW + lumaSE) * 0.03125, 0.0078125);
    float rcpDirMin = 1.0 / (min(abs(dir.x), abs(dir.y)) + dirReduce);
    dir = clamp(dir * rcpDirMin, vec2(-4.0), vec2(4.0)) * uTexelSize;

    vec3 rgbA = 0.5 * (
        texture(uSceneTex, uv + dir * (1.0 / 3.0 - 0.5)).rgb +
        texture(uSceneTex, uv + dir * (2.0 / 3.0 - 0.5)).rgb
    );
    vec3 rgbB = rgbA * 0.5 + 0.25 * (
        texture(uSceneTex, uv + dir * -0.5).rgb +
        texture(uSceneTex, uv + dir *  0.5).rgb
    );
    float lumaB = dot(rgbB, luma);
    return (lumaB < lumaMin || lumaB > lumaMax) ? rgbA : rgbB;
}

void main() {
    vec3 color = (uUseFxaa == 1) ? sampleFxaa(vUv) : texture(uSceneTex, vUv).rgb;

    if (uUseSsao == 1) {
        float centerD = linearizeDepth(texture(uDepthTex, vUv).r);
        if (centerD < 0.85) {
            float occ = 0.0;
            vec2 ssaoOffsets[6] = vec2[](
                vec2( 2.0,  0.0), vec2(-2.0,  0.0),
                vec2( 0.0,  2.0), vec2( 0.0, -2.0),
                vec2( 3.0,  3.0), vec2(-3.0, -3.0)
            );
            for (int i = 0; i < 6; i++) {
                float sampleD = linearizeDepth(texture(uDepthTex, vUv + ssaoOffsets[i] * uTexelSize * 2.5).r);
                float diff = centerD - sampleD;
                if (diff > 0.001 && diff < 0.045) occ += 1.0;
            }
            color *= (1.0 - (occ / 6.0) * 0.28);
        }
    }

    if (uUseBloom == 1) {
        vec3 bloomAccum = vec3(0.0);
        vec2 bloomOffsets[8] = vec2[](
            vec2( 3.0,  0.0), vec2(-3.0,  0.0),
            vec2( 0.0,  3.0), vec2( 0.0, -3.0),
            vec2( 5.0,  5.0), vec2(-5.0,  5.0),
            vec2( 5.0, -5.0), vec2(-5.0, -5.0)
        );
        for (int i = 0; i < 8; i++) {
            vec3 s = texture(uSceneTex, vUv + bloomOffsets[i] * uTexelSize * 2.0).rgb;
            float bright = max(max(s.r, s.g), s.b);
            bloomAccum += s * smoothstep(0.82, 1.35, bright);
        }
        color += (bloomAccum / 8.0) * 0.38;
    }

    if (uUseVolumetric == 1 && uSunVisible > 0.01) {
        vec2 delta = (vUv - uSunScreenPos) * 0.03;
        vec2 sampleUv = vUv;
        float shaft = 0.0;
        for (int i = 0; i < 6; i++) {
            sampleUv -= delta;
            float d = texture(uDepthTex, clamp(sampleUv, 0.001, 0.999)).r;
            if (d > 0.995) shaft += 1.0;
        }
        float radialFade = clamp(1.0 - length(vUv - uSunScreenPos) * 0.85, 0.0, 1.0);
        color += vec3(1.0, 0.98, 0.90) * (shaft / 6.0) * radialFade * uSunVisible * 0.14;
    }

    float gradeLuma = dot(color, vec3(0.299, 0.587, 0.114));
    color = mix(vec3(gradeLuma), color, 1.24);
    color = (color - 0.5) * 1.04 + 0.5;
    color *= vec3(0.96, 1.03, 1.05);
    float vignette = 1.0 - smoothstep(0.45, 1.25, length(vUv - 0.5) * 1.6);
    color *= (0.94 + 0.06 * vignette);

    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
"""

  fun compileProgram(vertexSrc: String, fragmentSrc: String): Int {
    val vs = compileShader(GLES32.GL_VERTEX_SHADER, vertexSrc)
    val fs = compileShader(GLES32.GL_FRAGMENT_SHADER, fragmentSrc)
    val program = GLES32.glCreateProgram()
    GLES32.glAttachShader(program, vs)
    GLES32.glAttachShader(program, fs)
    GLES32.glLinkProgram(program)

    val linkStatus = IntArray(1)
    GLES32.glGetProgramiv(program, GLES32.GL_LINK_STATUS, linkStatus, 0)
    if (linkStatus[0] == 0) {
      val log = GLES32.glGetProgramInfoLog(program)
      Log.e(TAG, "Program link failed: $log")
      GLES32.glDeleteProgram(program)
      return 0
    }
    GLES32.glDeleteShader(vs)
    GLES32.glDeleteShader(fs)
    return program
  }

  private fun compileShader(type: Int, src: String): Int {
    val shader = GLES32.glCreateShader(type)
    GLES32.glShaderSource(shader, src)
    GLES32.glCompileShader(shader)
    val compiled = IntArray(1)
    GLES32.glGetShaderiv(shader, GLES32.GL_COMPILE_STATUS, compiled, 0)
    if (compiled[0] == 0) {
      val log = GLES32.glGetShaderInfoLog(shader)
      Log.e(TAG, "Shader compile error ($type): $log")
      GLES32.glDeleteShader(shader)
      return 0
    }
    return shader
  }
}
