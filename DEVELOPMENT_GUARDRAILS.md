# OSRS HD Enhanced — Development Guardrails

This repository is an experimental, independent fork of 117 HD. It is not an approved RuneLite Plugin Hub release.

## Non-negotiable requirements

1. Account safety and Jagex/RuneLite compliance take priority over visual quality and speed.
2. Do not modify the user's installed RuneLite client, game cache, Jagex Launcher, or other OSRS projects.
3. Do not add automation, input simulation, gameplay assistance, hidden information, or other gameplay advantages.
4. Preserve original OSRS model geometry and recognizable designs. Prefer rendering-only changes.
5. Do not import RS3 assets.
6. Preserve upstream notices and licenses. Audit every redistributed texture, shader, font, and other asset independently.
7. Do not describe this fork as approved, safe from bans, or Plugin Hub eligible without an authoritative review.
8. Keep development on the dedicated `enhanced/prototype` branch. Never force-push or rewrite upstream history.

## Initial source audit

- Upstream project: https://github.com/117HD/RLHD
- Upstream code license: BSD 2-Clause; retain required notices and disclaimer.
- The upstream repository explicitly states that third-party assets are not covered by the BSD license.
- `src/main/resources/rs117/hd/scene/textures/000_licenses.txt` identifies multiple third-party texture sources and a group of Jagex-derived assets used under the Jagex Fan Content Policy. These require separate review before redistribution.
- A source-code license does not grant permission to redistribute Jagex intellectual property or third-party assets beyond their respective terms.

## Prototype sequence

1. Record the exact upstream base commit and inspect the complete source and asset inventory.
2. Resolve asset redistribution questions and check current Jagex and RuneLite rules, including Plugin Hub policy on competing forks.
3. Establish a reproducible Java 11 / Gradle build matching the repository's wrapper and dependency declarations.
4. Build and test the unmodified baseline before changing rendering behavior.
5. Make small, isolated rendering-only changes with before/after evidence and regression tests.
6. Verify GPU resource lifecycle, stability, performance, and compatibility on supported hardware.
7. Seek maintainer clarification where policy is ambiguous. Do not bypass review or install an unapproved build on the user's live account.

## Current status

This document records project guardrails only. It does not claim that the baseline has been compiled, that graphics code has been changed, that visual testing has occurred, or that RuneLite/Jagex has approved the fork.
