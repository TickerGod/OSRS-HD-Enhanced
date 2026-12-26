# Prototype packaging and asset review

Scope: OSRS HD Enhanced, branch `enhanced/prototype`, reviewed against baseline `81bf608c8a16d6d617cd762747a22a863dc348e7`. This is an internal engineering inventory, not legal clearance or approval.

## Packaging and review gate

- The inherited `runelite-plugin.properties` specifies `build=standard` and `plugins=rs117.hd.HdPlugin`. It still identifies the upstream 117 HD project. Before any submission, agree with RuneLite maintainers on a distinct, non-conflicting identity and whether a separate fork is acceptable. Do not install both renderers or publish this prototype as 117 HD.
- RuneLite Plugin Hub's standard packager replaces a project's Gradle build files. Accordingly the complete upstream BSD-2-Clause notice is now also a normal resource at `src/main/resources/META-INF/LICENSE`, not reliant on a custom Jar task. Our CI compares the root notice and both archives byte-for-byte and checks the inherited texture notices.
- The source-only manifest submission specifies a repository URL and reviewed commit. A successful prototype JAR, including the local shadow JAR, is not proof of acceptance; official review checks game-rule and security compliance. No submission was made.
- The test-only Mesa/EGL workflow executes isolated GLSL fragments on a software driver. It adds no runtime dependency to the plugin and never launches RuneLite. It does not establish performance or correctness of all game shader permutations.

## Asset inventory

The baseline Git tree contains 197 PNG/JPEG files: 194 in `src/main/resources/rs117/hd/scene/textures/`, one runtime logo (`src/main/resources/rs117/hd/logo.png`), and two repository/IDE icons (`icon.png`, `.idea/icon.png`). No font or audio files with the usual font/audio extensions were found in that tree. This is an extension-based inventory, not a license assignment to every file.

The upstream texture notice at `src/main/resources/rs117/hd/scene/textures/000_licenses.txt` includes:

| Category | Status |
| --- | --- |
| Original code / explicitly BSD-licensed texture entries | Preserve full notices; the BSD code license is not automatically a license for every image. |
| Textures marked CC0 by upstream (AmbientCG, 3dtextures, TextureCan, some contributor assets) | Record exact asset and source mapping, verify specific grants and variants before public release. |
| Unsplash and Pexels derivatives | Check relevant source terms, original source identity, and redistribution restrictions. |
| Infernal cape permission, AI-generated plank permission explicitly mentioning forks, contributor-provided normal maps | Retain existing attribution; confirm the applicable permission scope and variant provenance. The fork wording applies to that plank entry only. |
| STONE linked to a blog image | No explicit license identified in the inherited entry; obtain permission or resolve with the maintainer before distribution. |
| Jagex-derived textures listed in the notice (brick, leaves, bars, roads, roof, stone patterns, etc.) | Explicitly excluded from BSD; Jagex fan-content terms are limited and not evidence of approval for a new plugin. Obtain appropriate clarification before redistribution. |
| Runtime logo and two repository icons | Confirm rights and identity; do not imply affiliation with 117 HD or Jagex. |

No image, game model, water type, texture, configuration default or asset notice was changed in this batch. This does not prove the inherited asset set is cleared for redistribution. Keep prototype artifacts restricted to development until the asset-by-asset provenance and Plugin Hub review gates are resolved.

## Official sources checked

- RuneLite Plugin Hub submission and standard build process: https://github.com/runelite/plugin-hub/blob/master/README.md
- RuneLite review scope: https://github.com/runelite/runelite/wiki/Plugin-Hub-Review
- Jagex Fan Content Policy: https://legal.jagex.com/docs/policies/fan-content-policy
- Jagex restrictions on macro and client features: https://legal.jagex.com/docs/rules/macro-and-client-features-not-permitted

Do not modify the installed game client, game cache or other projects. Do not use the prototype with a live account before appropriate review.

## Immutable image baseline and follow-up review

The [asset blob inventory](ASSET_BLOB_INVENTORY.tsv) records each of the 197 tracked PNG/JPEG paths, Git blob identities and byte lengths from verified baseline `6c317d0149438c8d6c115dfadef636d4e5ad0f03`. CI now checks the tracked inventory and exact working-tree image bytes. This is a preservation gate, not evidence that any inherited image has been licensed for new distribution. The per-image legal provenance and missing permission decisions remain unresolved.

The current Plugin Hub guidance recommends contributing compatible changes to an existing plugin where possible to reduce fragmentation. A separately reviewed fork must not assume that the upstream plugin's approval extends to it. Keep the inherited implementation distinct from any approved installation until maintainer clarification and the rights audit are complete.

This batch uses only shader arithmetic, conditional texture sampling and test-only synthetic textures in Mesa. It adds no game assets, runtime dependencies, settings or account communications. The actual GPU frame-time effect is unmeasured; software fixtures validate output and sampling semantics, not FPS.
