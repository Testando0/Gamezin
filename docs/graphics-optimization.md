# REDGOV — gráficos e otimização (2.8)

## Arquitetura real

O REDGOV **não é Unity**. É um app Android nativo em Kotlin:

- HUD em Jetpack Compose (`app/src/main/java/com/example/ui/`);
- renderer próprio em OpenGL ES 3.2 (`GLES32`, GLSL `#version 300 es`),
  `minSdk 24`, em `engine/graphics/GhostCityRenderer.kt`;
- mundo procedural + modelos `.rgm.b64` (zlib+base64, cor por vértice,
  **sem UV utilizável, sem tangentes e sem texturas**);
- simulação em `game/simulation/GameSimulation.kt`, áudio procedural
  sintetizado em `game/audio/SoundEffectsEngine.kt` (sem arquivos de som).

Por isso técnicas de Unity/URP/HDRP não se aplicam literalmente; cada item
abaixo é a implementação equivalente e real neste renderer.

## O que já existia antes da 2.8

- Perfis LEVE/MÉDIO/MÁXIMO com escala de superfície e shader rápido
  `mediump` no LEVE;
- céu procedural de golden hour fixo, sombras dinâmicas PCF 4 taps +
  blob shadows, reflexo de ambiente procedural, SSAO/bloom/volumétrico/FXAA
  num post pass único, neblina;
- materiais por cor de vértice com specular simples;
- mundo estático em **um** mesh batchado, chunks `.rgm` com culling só por
  distância, LOD simplificado de NPC só no LEVE, teto de 12 skinned;
- FPS medido (sem uso adaptativo), preset inicial por RAM;
- áudio procedural mono 44,1 kHz sem teto de vozes;
- APK de 65,3 MB porque o WebRTC empacotava x86/x86_64 (só emulador).

## O que a 2.8 implementou

1. **Perfis LEVE/MÉDIO/ALTO/ULTRA + Automático ligado por padrão.**
   Teto por RAM total (2 GB → LEVE; 4 GB → MÉDIO abrindo em LEVE;
   6 GB → ALTO; 12 GB → ULTRA). Governador adaptativo puro/testável
   (`AdaptiveQuality.kt`): EMA de frame time, histerese, sustentação e
   cooldown; desce resolução dinâmica quantizada (DRS) antes do preset e
   sobe na ordem inversa. Seleção manual desliga o automático.
   Preset/automático/motion blur persistem em SharedPreferences sem tocar
   no save do jogo.
2. **Frustum culling real** (`Frustum.kt`, planos de Gribb–Hartmann da
   view-projection column-major, teste de esfera conservador) em chunks de
   modelo, mundo estático, veículos, NPCs, remotos, água, blob shadows e
   casters de sombra. `ModelChunk` ganhou bounds Y reais. Shadow pass com
   alcance coerente com o ortho de 72 m (~52 m + raio), não mais 130 m.
3. **Mundo estático em chunks espaciais** (~90 m) a partir das mesmas
   caixas/árvores/canteiros/postes, geometria/cores/materiais idênticos,
   bounds calculados dos vértices reais (inclui yaw). Chão/estrada gigantes
   ficam num chunk próprio sempre visível e fora do shadow pass.
4. **Ciclo dia/noite dinâmico** (`EnvironmentCycle.kt`): começa às 17:40 no
   golden hour anterior (mesma paleta/sol), dia completo em 12 min,
   keyframes noite/amanhecer/meio-dia/golden/entardecer alimentando céu,
   neblina, ambiente, sol/lua e exposição nos shaders rápido/HQ/céu/post.
   Janelas/lâmpadas/neon mais fortes à noite, estrelas procedurais no céu
   HQ, sombra dinâmica desligada com sol baixo/noite (blob instanciada
   assume), noite jogável (nunca breu total).
5. **Materiais/iluminação HQ**: GGX + geometria Smith + Fresnel-Schlick no
   lugar do specular simples; perturbação de normal procedural via
   derivadas (relevo de asfalto/tijolo/laje/madeira/fachada); SSS simulado
   barato (wrap + contraluz) só em folhagem; reflexo de ambiente procedural
   mantido como alternativa leve ao SSR. Shader rápido ganhou ambiente
   dinâmico, specular barato p/ carro/vidro e emissivo noturno. Post com
   tonemap ACES aproximado + exposição do ambiente, `far` correto no
   `linearizeDepth` (uniform) e motion blur de câmera opcional barato
   (só ALTO/ULTRA, liga/desliga + intensidade no modal; HUD nunca borra).
6. **LOD por preset**: distância de NPC simplificado e teto de skinned por
   preset (LEVE mais agressivo), detalhes pequenos de veículo cortados
   longe conforme o preset, sem remover funcionalidade.
7. **GPU instancing real** nas blob shadows: buffer dinâmico
   reutilizado/pool, **1 draw call** para todas, contado no diagnóstico.
   O batching estático foi mantido (é melhor que instancing p/ arquitetura).
8. **Diagnóstico real no modal de gráficos** (~2x/s, sem push de HUD por
   frame): FPS, frame médio e p95 (ring buffer), draw calls e triângulos
   contados nos draws de verdade, chunks desenhados/total (modelo e mundo),
   preset efetivo + automático/manual, escala de resolução atual, heap
   Java + nativo em MB e hora do ciclo.
9. **Áudio**: teto de 8 vozes one-shot simultâneas (semáforo, excedente
   descartado), API posicional estéreo (atenuação + pan equal-power, helper
   puro testável) ligada em tiro de NPC, buzina remota e batida; ambiente
   procedural por região/hora (cidade/parque/água/rodovia/interior, pássaros
   de dia, grilos à noite) em volume baixo, com guarda contra loops
   duplicados e parada em background. Sem arquivos novos.
10. **Build**: `abiFilters` arm64-v8a + armeabi-v7a, release com
    minify + shrink ligados, versão 2.8.0/versionCode 30. Nenhuma
    dependência usada foi removida. O CI continua compilando
    `assembleDebug` (workflow não foi mexido nesta etapa local).

## O que NÃO entrou, e por quê (baseado no código)

- **HDRI em arquivo, normal maps em textura, texture streaming/compressão
  de texturas**: os assets são `.rgm.b64` com cor por vértice, sem UV
  utilizável, sem tangentes e sem nenhuma textura de superfície. Não há o
  que streamar/comprimir. Alternativas usadas: céu/ambiente procedural
  dinâmico (faz o papel do HDRI na iluminação e no reflexo) e perturbação
  de normal procedural via derivadas (relevo sem textura).
- **SSR (Screen Space Reflections)**: ray marching em tela é caro e
  instável em GPU de entrada, e o post atual é um passe único sem buffer de
  normais. Alternativa usada: reflexo de ambiente procedural com Fresnel
  (carroceria/vidro/fachada), que já existia e agora segue o ciclo.
- **Occlusion culling por hardware/queries**: queries de oclusão em GLES
  mobile costumam custar mais do que economizam aqui; o ganho real veio de
  frustum + distância + chunks espaciais.
- **Mesh quantization / LOD de malha simplificada**: os modelos `.rgm` não
  têm níveis de detalhe gerados; simplificar malha em runtime arriscaria o
  visual. Fica como etapa offline (abaixo).
- **Tree shaking de recursos**: o equivalente real no Android é
  `minify + shrinkResources` no release (ligado agora) + corte de ABIs.

## Próximas etapas honestas

- Simplificação de malha LOD **offline** no conversor de modelos
  (`tools/convert_models.py`), gerando nível longe p/ prédios/carros;
- assets `.rgm` binários sem base64 (menor APK e carregamento mais rápido),
  quando o fluxo de envio permitir binário;
- texturas reais (albedo/normal) só se os packs de modelos passarem a
  trazer UV/tangentes — aí normal map e compressão ETC2/ASTC fazem sentido;
- teste no Galaxy A14 do Redzin: FPS real, calor, noite legível, cabeça no
  carro (2.7.1) e multiplayer/voz com dois celulares continuam pendentes.
  Nada aqui foi afirmado como "perfeito" sem esse teste.
