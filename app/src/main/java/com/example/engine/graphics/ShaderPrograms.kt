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
uniform float uTime;
uniform highp vec3 uCameraPos; // highp igual ao vertex: mediump quebra o link no Mali e o mundo some

out vec4 fragColor;

// Ruido procedural barato (valor, sem sin) para quebrar superficies chapadas.
// Coordenadas com mod para nao estourar a precisao mediump longe da origem.
float hashNoSin(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float valueNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hashNoSin(i);
    float b = hashNoSin(i + vec2(1.0, 0.0));
    float c = hashNoSin(i + vec2(0.0, 1.0));
    float d = hashNoSin(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}


// Valor + gradiente analitico (4 hashes): relevo sem amostras extras.
vec3 valueNoiseGrad(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    vec2 du = 6.0 * f * (1.0 - f);
    float a = hashNoSin(i);
    float b = hashNoSin(i + vec2(1.0, 0.0));
    float c = hashNoSin(i + vec2(0.0, 1.0));
    float d = hashNoSin(i + vec2(1.0, 1.0));
    float h = a + (b - a) * u.x + (c - a) * u.y + (a - b - c + d) * u.x * u.y;
    vec2 g = du * (vec2(b - a, c - a) + (a - b - c + d) * u.yx);
    return vec3(h, g);
}

void main() {
    vec3 N = normalize(vNormal);
    vec3 albedo = vColor;
    float emissive = vEmissive;
    float noiseFade = 1.0 - vFogFactor;

    // Detalhe procedural barato: janelas com moldura, lajes, tijolo, asfalto
    if (vMatKind > 1.5 && vMatKind < 2.5 && abs(N.y) < 0.45) {
        float facadeNoise = valueNoise(mod(vec2(vWorldPos.x + vWorldPos.z, vWorldPos.y) * 0.22, 192.0));
        albedo *= 0.96 + facadeNoise * 0.08 * noiseFade;
        float wy = fract(vWorldPos.y * 0.34);
        float slab = step(wy, 0.07);
        albedo *= (1.0 - slab * 0.22);
        if (vWorldPos.y > 4.2) {
            vec2 w = fract(vec2(vWorldPos.x + vWorldPos.z, vWorldPos.y * 0.8) * 0.42);
            float frameEdge = step(w.x, 0.16) + step(0.84, w.x) + step(w.y, 0.20) + step(0.82, w.y);
            if (w.x > 0.16 && w.x < 0.84 && w.y > 0.20 && w.y < 0.82) {
                float mullion = step(abs(w.x - 0.5), 0.035);
                float cellHashF = fract((floor(vWorldPos.x + vWorldPos.z) * 7.0 + floor(vWorldPos.y) * 13.0) * 0.37);
                vec3 glass = mix(vec3(0.30, 0.44, 0.64), vec3(0.98, 0.72, 0.42), step(0.45, cellHashF));
                albedo = mix(glass, albedo * 0.55, mullion);
                emissive = max(emissive, step(0.55, cellHashF) * 0.32);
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
        float asphaltNoise = valueNoise(mod(vWorldPos.xz * 0.30, 192.0));
        albedo *= 0.94 + asphaltNoise * 0.12 * noiseFade;
    } else if (vMatKind < 0.5 && abs(N.y) < 0.45) {
        float brickY = fract(vWorldPos.y * 2.2);
        float brickX = fract((vWorldPos.x + vWorldPos.z) * 1.1 + floor(vWorldPos.y * 2.2) * 0.5);
        float mortar = step(brickY, 0.08) + step(brickX, 0.05);
        albedo *= (1.0 - min(mortar, 1.0) * 0.10);
        float wallNoise = valueNoise(mod(vec2(vWorldPos.x + vWorldPos.z, vWorldPos.y) * 0.35, 192.0));
        albedo *= 0.95 + wallNoise * 0.10 * noiseFade;
    } else if (vMatKind > 5.5 && vMatKind < 6.5 && N.y > 0.9) {
        vec2 g = fract(vWorldPos.xz * 3.1);
        albedo *= (0.90 + step(0.82, g.x) * 0.18);
        float grassNoise = valueNoise(mod(vWorldPos.xz * 0.20, 192.0));
        albedo *= 0.92 + grassNoise * 0.16 * noiseFade;
    } else if (vMatKind > 6.5 && vMatKind < 7.5) {
        vec2 t = fract(vWorldPos.xz * 0.85);
        float seam = step(0.94, t.x) + step(0.94, t.y);
        albedo *= (1.0 - min(seam, 1.0) * 0.08);
        float walkNoise = valueNoise(mod(vWorldPos.xz * 0.26, 192.0));
        albedo *= 0.96 + walkNoise * 0.08 * noiseFade;
        // Calcadao em ondas estilo Rio (so no chao da praca/calcadas)
        if (N.y > 0.9 && vWorldPos.y < 0.30) {
            float wave = sin(vWorldPos.x * 0.85 + sin(vWorldPos.z * 0.50) * 1.7);
            float band = smoothstep(0.25, 0.75, wave);
            albedo = mix(albedo, vec3(0.16, 0.20, 0.30), band * 0.55);
        }
    }

    // Relevo procedural em duas escalas: grao fino + ondulacao media, com
    // cavidade escurecendo (AO de micro-relevo). Luz rasante pega nas
    // micro-irregularidades do asfalto/fachada/parede.
    bool reliefGround = vMatKind > 0.5 && vMatKind < 1.5 && N.y > 0.9;
    bool reliefWall = ((vMatKind > 1.5 && vMatKind < 2.5) || vMatKind < 0.5) && abs(N.y) < 0.45;
    if (reliefGround || reliefWall) {
        vec2 rp = reliefGround ? vWorldPos.xz
            : vec2(vWorldPos.x + vWorldPos.z, vWorldPos.y);
        float rScale = reliefGround ? 4.5 : 3.0;
        float rStrength = (reliefGround ? 0.80 : 0.20) * noiseFade;
        vec2 rBase = mod(rp * rScale, 192.0);
        vec3 n1 = valueNoiseGrad(rBase);
        vec3 n2 = valueNoiseGrad(mod(rp * rScale * 2.7 + 37.0, 192.0));
        vec2 grad = (n1.yz + n2.yz * 0.45) * rStrength;
        float height = n1.x * 0.7 + n2.x * 0.3;
        albedo *= reliefGround ? (0.86 + height * 0.28 * noiseFade)
            : (0.94 + height * 0.12 * noiseFade);
        if (reliefGround) {
            N = normalize(N + vec3(-grad.x, 0.0, -grad.y));
        } else {
            vec3 tangent = normalize(vec3(-N.z, 0.0, N.x) + vec3(0.001));
            N = normalize(N - tangent * grad.x - vec3(0.0, grad.y, 0.0));
        }
    }

    // Agua de lago/rio (vidro horizontal azul): receita classica de shader
    // de agua estilizada -- cor profunda/rasa pela altura da onda, reflexo
    // do ceu por fresnel de Schlick (limitado p/ nao estourar no
    // entardecer), glitter estreito do sol e espuma so na crista quebrada
    // por ruido. Vitrine vertical e vidro de carro intocados.
    float waterSurface = 0.0;
    vec3 waterColor = vec3(0.0);
    if (vMatKind > 3.5 && vMatKind < 4.5 && N.y > 0.9 && albedo.b > 0.45) {
        waterSurface = 1.0;
        float wt = mod(uTime, 250.0);
        vec2 wp = vWorldPos.xz;
        // 3 ondas direcionais: altura + derivada analitica p/ a normal
        float ph1 = dot(wp, vec2(0.83, 0.55)) * 0.55 + wt * 1.15;
        float ph2 = dot(wp, vec2(-0.47, 0.88)) * 0.95 + wt * 1.55;
        float ph3 = dot(wp, vec2(0.24, -0.97)) * 1.90 + wt * 2.30;
        float wheight = (sin(ph1) * 0.50 + sin(ph2) * 0.32 + sin(ph3) * 0.18) * 0.5 + 0.5;
        vec2 wgrad = vec2(0.83, 0.55) * (cos(ph1) * 0.50 * 0.55)
                   + vec2(-0.47, 0.88) * (cos(ph2) * 0.32 * 0.95)
                   + vec2(0.24, -0.97) * (cos(ph3) * 0.18 * 1.90);
        vec3 det = valueNoiseGrad(mod(wp * 2.6 + vec2(wt * 0.35, -wt * 0.22), 192.0));
        wgrad += det.yz * 0.10;
        wgrad *= 0.25 + 0.75 * noiseFade; // longe acalma, sem listra no horizonte
        vec3 wN = normalize(vec3(-wgrad.x * 0.16, 1.0, -wgrad.y * 0.16));
        vec3 wV = normalize(uCameraPos - vWorldPos);
        vec3 wL = normalize(uSunDir);
        float cosT = max(dot(wN, wV), 0.0);
        float fres = 0.02 + 0.98 * pow(1.0 - cosT, 5.0);
        vec3 deepCol = vec3(0.015, 0.15, 0.29);
        vec3 shallowCol = vec3(0.05, 0.36, 0.50);
        vec3 body = mix(deepCol, shallowCol, wheight * 0.75 + det.x * 0.25);
        // reflexo do ceu do entardecer, teto de 55% p/ nao virar espelho branco
        vec3 wR = reflect(-wV, wN);
        vec3 skyCol = mix(vec3(0.85, 0.50, 0.38), vec3(0.30, 0.42, 0.68),
            clamp(wR.y * 1.6, 0.0, 1.0));
        vec3 wcol = mix(body, skyCol, clamp(fres, 0.0, 1.0) * 0.55);
        // glitter do sol: caminho estreito e dancante
        vec3 wH = normalize(wL + wV);
        float ndh = max(dot(wN, wH), 0.0);
        float ndh2 = ndh * ndh; float ndh4 = ndh2 * ndh2;
        float ndh8 = ndh4 * ndh4; float ndh16 = ndh8 * ndh8;
        float ndh32 = ndh16 * ndh16; float ndh64 = ndh32 * ndh32;
        wcol += vec3(1.0, 0.62, 0.34) * (ndh64 * ndh64 * ndh64 * ndh64) * 1.3;
        wcol += vec3(1.0, 0.70, 0.42) * ndh8 * 0.05;
        // espuma fina so na crista, quebrada pelo ruido (nada de placa branca)
        float foam = smoothstep(0.80, 0.96, wheight)
                   * smoothstep(0.45, 0.75, det.x) * 0.28;
        wcol = mix(wcol, vec3(0.85, 0.92, 0.95), foam);
        waterColor = wcol;
        N = wN;
    }

    float hemi = N.y * 0.5 + 0.5;
    vec3 ambient = mix(vec3(0.34, 0.26, 0.21), vec3(0.48, 0.60, 0.88), hemi) * 0.50 * albedo;
    // Wrap lighting: volume suave em vez de face chapada (anti-2D)
    float diff = clamp((dot(N, uSunDir) + 0.45) / 1.45, 0.0, 1.0);
    diff *= diff;
    // AO falso perto do chao e em faces viradas para baixo
    float ao = mix(0.72, 1.0, clamp(vWorldPos.y / 2.2, 0.0, 1.0)) * mix(0.80, 1.0, hemi);
    vec3 lit = (ambient + diff * albedo * vec3(1.08, 0.74, 0.48)) * ao + albedo * emissive;
    // Grade quente/saturada estilo Rio Rise
    float luma = dot(lit, vec3(0.299, 0.587, 0.114));
    lit = mix(vec3(luma), lit, 1.16) * vec3(1.04, 0.99, 0.94);

    if (waterSurface > 0.5) lit = waterColor;

    // Brilho de verniz (3 = lataria, 4 = vidro): reflexo do sol que anda
    // com a camera + fresnel do ceu do entardecer. pow via multiplicacao.
    if (vMatKind > 2.5 && vMatKind < 4.5 && waterSurface < 0.5) {
        vec3 V = normalize(uCameraPos - vWorldPos);
        vec3 H = normalize(normalize(uSunDir) + V);
        float ndh = max(dot(N, H), 0.0);
        float ndh2 = ndh * ndh;
        float ndh4 = ndh2 * ndh2;
        float ndh8 = ndh4 * ndh4;
        float ndh16 = ndh8 * ndh8;
        float ndh32 = ndh16 * ndh16;
        // Corpo do carro e um material so: separar pela cor gravada.
        // Vidro quase branco-azulado, plastico/pneu cinza escuro, resto pintura.
        float carLum = dot(albedo, vec3(0.299, 0.587, 0.114));
        float carSat = max(albedo.r, max(albedo.g, albedo.b))
            - min(albedo.r, min(albedo.g, albedo.b));
        bool carGlass = vMatKind < 3.5 && albedo.b - albedo.r > 0.03
            && carLum > 0.88 && carSat < 0.13;
        bool carTrim = vMatKind < 3.5 && carLum < 0.30 && carSat < 0.08;
        bool glass = vMatKind > 3.5 || carGlass;
        float spec = glass ? ndh32 * ndh32 : ndh32;
        float fres = 1.0 - max(dot(N, V), 0.0);
        fres = fres * fres * fres;
        vec3 R = reflect(-V, N);
        vec3 envCol = mix(vec3(0.98, 0.62, 0.42), vec3(0.35, 0.45, 0.75),
            clamp(R.y * 0.5 + 0.5, 0.0, 1.0));
        float specStrength = carTrim ? 0.05 : (glass ? 0.95 : 0.65);
        float envWeight = carTrim ? 0.0 : (glass ? 0.65 : 0.40);
        float envBase = carTrim ? 0.0 : (glass ? 0.30 : 0.12);
        if (carGlass) lit = mix(lit, vec3(0.08, 0.12, 0.18), 0.55 * noiseFade);
        lit += (vec3(1.08, 0.74, 0.48) * spec * specStrength
            + envCol * (envBase + fres * envWeight)) * noiseFade;
    }

    fragColor = vec4(mix(lit, uFogColor, vFogFactor), 1.0);
}
"""

  const val SKY_FAST_FRAGMENT_SHADER = """#version 300 es
precision highp float;
in vec3 vDir;
uniform vec3 uSunDir;
uniform float uTime;
out vec4 fragColor;

// Nuvens realistas baratas: fbm de 4 oitavas + luz amostrada na direcao do sol
float hashNoSin(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float valueNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hashNoSin(i);
    float b = hashNoSin(i + vec2(1.0, 0.0));
    float c = hashNoSin(i + vec2(0.0, 1.0));
    float d = hashNoSin(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p) {
    float s = valueNoise(p) * 0.5;
    p = p * 2.03 + 11.7;
    s += valueNoise(p) * 0.25;
    p = p * 2.01 + 5.3;
    s += valueNoise(p) * 0.125;
    p = p * 2.02 + 3.1;
    s += valueNoise(p) * 0.0625;
    return s / 0.9375;
}

void main() {
    vec3 dir = normalize(vDir);
    float h = clamp(dir.y, 0.0, 1.0);
    vec3 sky = mix(vec3(0.98, 0.62, 0.42), vec3(0.20, 0.34, 0.68), sqrt(h));
    sky = mix(sky, vec3(0.96, 0.48, 0.52), (1.0 - h) * (1.0 - h) * 0.45);
    float sunDot = max(dot(dir, uSunDir), 0.0);

    if (dir.y > 0.02) {
        // Plano de nuvens em perspectiva; uTime com volta de 250s sem salto
        vec2 cloudUv = dir.xz / (max(dir.y, 0.02) + 0.12) * 1.30
            + vec2(uTime * 0.008, uTime * 0.004) + vec2(2.0, 0.7);
        float warpX = fbm(cloudUv * 0.8 + 7.3);
        float warpY = fbm(cloudUv * 0.8 + vec2(1.9, 4.2));
        vec2 warped = cloudUv + (vec2(warpX, warpY) - 0.5) * 0.55;
        float dens = fbm(warped * 1.5);
        // Densidade deslocada p/ o sol: borda acende, miolo fica em sombra
        float densSun = fbm((warped + vec2(0.35, -0.55)) * 1.5);
        float cloud = smoothstep(0.42, 0.68, dens) * smoothstep(0.005, 0.09, dir.y);
        float light = clamp(0.45 + (dens - densSun) * 3.4, 0.0, 1.0);
        float core = smoothstep(0.58, 0.88, dens);
        vec3 shadowCol = vec3(0.34, 0.28, 0.47);
        vec3 midCol = vec3(0.86, 0.55, 0.56);
        vec3 litCol = vec3(1.08, 0.88, 0.68);
        vec3 cloudCol = mix(shadowCol, midCol, light);
        cloudCol = mix(cloudCol, litCol, light * smoothstep(0.3, 0.9, sunDot));
        cloudCol *= 1.0 - 0.38 * core * (1.0 - light);
        sky = mix(sky, cloudCol, cloud * (0.72 + 0.28 * core));
    }

    sky += vec3(1.0, 0.62, 0.34) * (sunDot * sunDot * sunDot * 0.45);
    sky += vec3(1.0, 0.85, 0.62) * smoothstep(0.9975, 0.9993, sunDot) * 0.9;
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

// Ruido procedural de valor + fbm (2 oitavas): variacao organica de superficie
// sem textura, no lugar do hash em blocos que cintilava de longe.
float hash21(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
}

float valueNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p) {
    return valueNoise(p) * 0.65 + valueNoise(p * 2.13 + vec2(17.3, 9.1)) * 0.35;
}

vec3 sampleProceduralSky(vec3 dir) {
    float h = clamp(dir.y, -0.2, 1.0);
    vec3 zenith = vec3(0.20, 0.34, 0.68);
    vec3 horizon = vec3(0.98, 0.62, 0.42);
    vec3 ground = vec3(0.36, 0.27, 0.22);
    vec3 sky = h >= 0.0 ? mix(horizon, zenith, pow(h, 0.65)) : mix(horizon, ground, clamp(-h * 3.0, 0.0, 1.0));
    float sunDisc = pow(max(dot(dir, normalize(uSunDir)), 0.0), 48.0);
    return sky + vec3(1.0, 0.62, 0.34) * sunDisc * 1.2;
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
    float dist = length(uCameraPos - vWorldPos);
    // Detalhe fino do ruido some com a distancia para nao cintilar
    float detailFade = clamp(1.0 - (dist - 35.0) / 45.0, 0.0, 1.0);
    vec3 albedo = vColor;
    float roughness = 0.72;
    float emissiveBoost = vEmissive;

    bool isWater = false;
    if (matKind == 1) {
        float patchNoise = fbm(vWorldPos.xz * 0.16);
        float grainNoise = valueNoise(vWorldPos.xz * 2.4);
        albedo *= (0.90 + 0.20 * patchNoise) * mix(1.0, 0.94 + 0.12 * grainNoise, detailFade);
        roughness = 0.82;
    } else if (matKind == 2) {
        if (abs(N.y) < 0.45) {
            float wx = fract(vWorldPos.x * 0.42 + vWorldPos.z * 0.42);
            float wy = fract(vWorldPos.y * 0.34);
            bool inWindow = (wx > 0.18 && wx < 0.82) && (wy > 0.22 && wy < 0.78) && (vWorldPos.y > 4.2);
            if (inWindow) {
                float cellHash = fract(sin(dot(floor(vec2(vWorldPos.x + vWorldPos.z, vWorldPos.y * 0.34)), vec2(27.1, 61.7))) * 9143.2);
                vec3 glassCol = mix(vec3(0.30, 0.45, 0.68), vec3(1.0, 0.72, 0.42), step(0.45, cellHash));
                // Caixilho central + reflexo diagonal no vidro
                float mullion = step(abs(wx - 0.5), 0.03) + step(abs(wy - 0.5), 0.025);
                float streak = smoothstep(0.42, 0.5, wx + wy * 0.6) * smoothstep(0.78, 0.62, wx + wy * 0.6);
                glassCol += vec3(0.35, 0.42, 0.50) * streak * (1.0 - step(0.45, cellHash));
                albedo = mix(glassCol, albedo * 0.45, clamp(mullion, 0.0, 1.0));
                roughness = 0.12;
                emissiveBoost = max(emissiveBoost, step(0.55, cellHash) * 0.45);
            } else {
                float seam = step(0.94, wy);
                float balcony = step(wy, 0.10);
                albedo *= (1.0 - seam * 0.12 - balcony * 0.16);
                float facadeNoise = fbm(vec2(vWorldPos.x + vWorldPos.z, vWorldPos.y) * 0.22);
                albedo *= 0.96 + 0.08 * facadeNoise;
            }
        }
    } else if (matKind == 3) {
        // Separar vidro/plastico/pintura pela cor gravada no modelo
        float carLum = dot(albedo, vec3(0.299, 0.587, 0.114));
        float carSat = max(albedo.r, max(albedo.g, albedo.b))
            - min(albedo.r, min(albedo.g, albedo.b));
        if (albedo.b - albedo.r > 0.03 && carLum > 0.88 && carSat < 0.13) {
            albedo = vec3(0.08, 0.12, 0.18);
            roughness = 0.06;
        } else if (carLum < 0.30 && carSat < 0.08) {
            roughness = 0.85;
        } else {
            roughness = 0.14;
        }
    } else if (matKind == 4) {
        roughness = 0.08;
        emissiveBoost = max(emissiveBoost, 0.12);
        // Agua horizontal azul: mesma receita do LEVE com mais detalhe.
        // Sem isso o vidro generico estourava de branco no MAXIMO.
        if (N.y > 0.9 && albedo.b > 0.45) {
            float wt = mod(uTime, 250.0);
            vec2 wp = vWorldPos.xz;
            float ph1 = dot(wp, vec2(0.83, 0.55)) * 0.55 + wt * 1.15;
            float ph2 = dot(wp, vec2(-0.47, 0.88)) * 0.95 + wt * 1.55;
            float ph3 = dot(wp, vec2(0.24, -0.97)) * 1.90 + wt * 2.30;
            float ph4 = dot(wp, vec2(-0.92, -0.39)) * 3.40 + wt * 3.10;
            float wheight = (sin(ph1) * 0.46 + sin(ph2) * 0.30
                           + sin(ph3) * 0.16 + sin(ph4) * 0.08) * 0.5 + 0.5;
            vec2 wgrad = vec2(0.83, 0.55) * (cos(ph1) * 0.46 * 0.55)
                       + vec2(-0.47, 0.88) * (cos(ph2) * 0.30 * 0.95)
                       + vec2(0.24, -0.97) * (cos(ph3) * 0.16 * 1.90)
                       + vec2(-0.92, -0.39) * (cos(ph4) * 0.08 * 3.40);
            float detN = fbm(wp * 2.6 + vec2(wt * 0.35, -wt * 0.22));
            float detNx = fbm(wp * 2.6 + vec2(0.35, 0.0) + vec2(wt * 0.35, -wt * 0.22));
            float detNz = fbm(wp * 2.6 + vec2(0.0, 0.35) + vec2(wt * 0.35, -wt * 0.22));
            wgrad += vec2(detNx - detN, detNz - detN) * 0.55;
            wgrad *= 0.25 + 0.75 * detailFade;
            vec3 wN = normalize(vec3(-wgrad.x * 0.16, 1.0, -wgrad.y * 0.16));
            float cosT = max(dot(wN, V), 0.0);
            float fres = 0.02 + 0.98 * pow(1.0 - cosT, 5.0);
            vec3 deepCol = vec3(0.015, 0.15, 0.29);
            vec3 shallowCol = vec3(0.05, 0.36, 0.50);
            vec3 body = mix(deepCol, shallowCol, wheight * 0.75 + detN * 0.25);
            vec3 skyCol = sampleProceduralSky(reflect(-V, wN));
            vec3 wcol = mix(body, skyCol, clamp(fres, 0.0, 1.0) * 0.55);
            vec3 wH = normalize(L + V);
            float ndh = max(dot(wN, wH), 0.0);
            wcol += vec3(1.0, 0.62, 0.34) * pow(ndh, 320.0) * 1.3;
            wcol += vec3(1.0, 0.70, 0.42) * pow(ndh, 8.0) * 0.05;
            float foam = smoothstep(0.80, 0.96, wheight)
                       * smoothstep(0.45, 0.75, detN) * 0.28;
            wcol = mix(wcol, vec3(0.85, 0.92, 0.95), foam);
            albedo = wcol;
            isWater = true; // cor final da agua, sem luz generica por cima
            roughness = 1.0;
            N = wN;
        }
    } else if (matKind == 5) {
        float pulse = 0.90 + 0.10 * sin(uTime * 2.6);
        emissiveBoost = max(emissiveBoost, 0.95) * pulse;
        roughness = 0.25;
    } else if (matKind == 6) {
        float blade = valueNoise(vWorldPos.xz * 3.0);
        float patchF = fbm(vWorldPos.xz * 0.14);
        albedo = mix(albedo * vec3(0.82, 0.95, 0.70), albedo * vec3(1.10, 1.08, 0.78), patchF);
        albedo *= mix(1.0, 0.93 + 0.14 * blade, detailFade);
        roughness = 0.90;
    } else if (matKind == 7) {
        vec2 tileUv = vWorldPos.xz * 0.85;
        vec2 tileFract = fract(tileUv);
        float border = step(0.94, tileFract.x) + step(0.94, tileFract.y);
        float checker = mod(floor(tileUv.x) + floor(tileUv.y), 2.0);
        albedo = albedo * (0.96 + 0.04 * checker) * (1.0 - clamp(border, 0.0, 1.0) * 0.10);
        float walkNoise = fbm(vWorldPos.xz * 0.26);
        albedo *= 0.96 + 0.08 * walkNoise;
        if (N.y > 0.9 && vWorldPos.y < 0.30) {
            float wave = sin(vWorldPos.x * 0.85 + sin(vWorldPos.z * 0.50) * 1.7);
            float band = smoothstep(0.20, 0.80, wave);
            albedo = mix(albedo, vec3(0.15, 0.19, 0.30), band * 0.60);
        }
        roughness = 0.50;
    } else if (matKind == 8) {
        float rings = 0.5 + 0.5 * sin(vWorldPos.y * 14.0);
        albedo *= (0.86 + 0.20 * rings);
        roughness = 0.92;
    } else if (matKind == 0) {
        float stain = fbm(vec2(vWorldPos.x + vWorldPos.z, vWorldPos.y) * 0.35);
        albedo *= (0.93 + 0.14 * stain);
        if (abs(N.y) < 0.45) {
            float brickY = fract(vWorldPos.y * 2.2);
            float brickX = fract((vWorldPos.x + vWorldPos.z) * 1.1 + floor(vWorldPos.y * 2.2) * 0.5);
            float mortar = step(brickY, 0.07) + step(brickX, 0.045);
            albedo *= (1.0 - clamp(mortar, 0.0, 1.0) * 0.12);
            roughness = 0.85;
        }
    }

    vec3 skyAmb = vec3(0.46, 0.58, 0.86);
    vec3 groundAmb = vec3(0.38, 0.28, 0.22);
    float hemi = N.y * 0.5 + 0.5;
    float ambIntensity = (uEnhancedAmbient == 1) ? 0.52 : 0.44;
    vec3 ambient = mix(groundAmb, skyAmb, hemi) * ambIntensity * albedo;

    float diff = max(dot(N, L), 0.0);
    vec3 sunColor = vec3(1.05, 0.72, 0.47) * 1.18;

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
        float reflWeight = (matKind == 3) ? 0.65 : (matKind == 4 ? 0.75 : 0.18);
        float reflBase = (matKind == 3) ? (roughness < 0.10 ? 0.35 : (roughness > 0.5 ? 0.0 : 0.16))
            : (matKind == 4 ? 0.30 : 0.0);
        reflectionTerm = envCol * (reflBase + fresnel * reflWeight);
    }

    float rim = pow(1.0 - max(dot(N, V), 0.0), 3.0) * 0.16;
    // Verniz automotivo / vidro: fresnel forte mesmo sem reflexo ligado
    float clearcoat = (matKind == 3 || matKind == 4)
        ? pow(1.0 - max(dot(N, V), 0.0), 4.0) * 0.38
        : 0.0;
    float ao = mix(0.74, 1.0, clamp(vWorldPos.y / 2.4, 0.0, 1.0));
    vec3 litColor = (ambient + (1.0 - shadow) * (diff * albedo * sunColor + spec * sunColor)) * ao
        + reflectionTerm + vec3(1.0, 0.62, 0.38) * rim
        + vec3(0.75, 0.82, 0.95) * clearcoat;
    litColor += albedo * emissiveBoost;
    if (isWater) litColor = albedo;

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
    vec3 zenith = vec3(0.18, 0.32, 0.66);
    vec3 horizon = vec3(0.98, 0.62, 0.42);
    vec3 sky = mix(horizon, zenith, pow(h, 0.55));
    sky = mix(sky, vec3(0.94, 0.46, 0.54), (1.0 - h) * (1.0 - h) * 0.42);

    if (dir.y > 0.03) {
        vec2 cloudUv = dir.xz / (dir.y + 0.25) * 1.4 + vec2(uTime * 0.008, uTime * 0.003);
        float n = noise(cloudUv * 2.2) * 0.65 + noise(cloudUv * 4.5) * 0.35;
        float cloud = smoothstep(0.56, 0.80, n) * smoothstep(0.03, 0.22, dir.y);
        sky = mix(sky, vec3(1.0, 0.78, 0.70), cloud * 0.50);
    }

    float sunDot = max(dot(dir, normalize(uSunDir)), 0.0);
    sky += vec3(1.0, 0.60, 0.32) * pow(sunDot, 18.0) * 0.65;
    sky += vec3(1.0, 0.82, 0.58) * smoothstep(0.996, 0.9992, sunDot) * 1.0;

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
        color += vec3(1.0, 0.72, 0.48) * (shaft / 6.0) * radialFade * uSunVisible * 0.18;
    }

    float gradeLuma = dot(color, vec3(0.299, 0.587, 0.114));
    color = mix(vec3(gradeLuma), color, 1.18);
    color = (color - 0.5) * 1.06 + 0.5;
    color *= vec3(1.05, 0.99, 0.93);
    float vignette = 1.0 - smoothstep(0.45, 1.25, length(vUv - 0.5) * 1.6);
    color *= (0.88 + 0.12 * vignette);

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
