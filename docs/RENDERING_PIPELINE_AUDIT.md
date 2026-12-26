# Rendering pipeline inspection — prototype pass 1

Branch: `enhanced/prototype`

## Findings

The inherited renderer already exposes final-image color controls in `HdPluginConfig`, including saturation, contrast, brightness, and a color-filter option. The shader path in `scene_frag.glsl` calls `applyColorAdjustments(outputColor.rgb)` and then `applyOutputCorrection(outputColor.rgb)` immediately before writing `FragColor`.

This means the safest first visual experiment is likely to tune and validate the existing color-adjustment path, not add a second post-processing pass or alter scene geometry. The inherited `Saturation` and `Contrast` enums provide bounded values around their defaults. We should preserve defaults and add any new preset only after confirming exactly how the current settings are wired into uniforms and how they interact with output correction.

## Why no shader change was made in this pass

- The baseline CI run has not completed: its compile/test step remains in progress.
- We have not yet inspected the full uniform update path for saturation/contrast and the complete implementation of `applyColorAdjustments`.
- A shader change without a successful baseline and focused regression coverage would be premature.
- No visual GPU comparison has been captured, so no claim of improved appearance or performance is made.

## Next implementation gate

1. Resolve the long-running baseline Gradle job and capture its final logs.
2. Trace config values through Java uniform updates into GLSL.
3. Add focused unit tests for any new preset mapping or bounded values.
4. Make one small rendering-only change that preserves the neutral/default output.
5. Re-run compile/tests and capture an actual before/after GPU comparison when a local test harness is available.

## Safety boundary

Do not change game assets, models, geometry, client behavior, or input handling. Do not install or run this experimental fork against the user's live account. Plugin Hub/Jagex review remains a separate requirement.
