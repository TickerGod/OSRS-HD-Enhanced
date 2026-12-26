# Baseline CI diagnosis and color-pipeline trace

## Baseline workflow result

Workflow run: https://github.com/TickerGod/OSRS-HD-Enhanced/actions/runs/51900620937
Commit tested: `0f0dd3cee98d65ceb8a0dc7edfb420c11da89a6a`
Job: `160462976683`

The run did not remain genuinely stuck. It completed with conclusion `cancelled`. Its log shows Java compilation and test compilation completed, then the test task reported:

```
JobSystemTests > testTasksWideParallel FAILED
java.lang.NullPointerException at JobSystemTests.java:121
The operation was canceled.
```

The failure is in the inherited broad-parallel job-system stress test, not in the graphics shader path. The source at line 121 waits on each queued task. The current evidence does not establish why a queued task reference is null or whether this is a race/environment issue. Do not suppress or exclude this test without understanding and fixing the underlying behavior. The workflow's `clean test` command prevented the subsequent assemble step from running after the test failure.

## Color pipeline trace (verified portions)

- `HdPluginConfig.saturation()` returns the configured percentage; its legacy dropdown default maps to 100%.
- `HdPluginConfig.contrast()` returns the configured percentage; its legacy dropdown default maps to 100%.
- `UBOGlobal` declares float properties named `saturation` and `contrast`.
- `uniforms/global.glsl` declares matching std140 float members in the same order.
- `utils/output_transform.glsl::applyColorAdjustments` reads `uboGlobal.saturation` and `uboGlobal.contrast`, applies saturation to HSV S and contrast around HSV V midpoint 0.5.
- `scene_frag.glsl` invokes `applyColorAdjustments` immediately before output correction.

## Remaining trace gap

The exact Java assignment from config values to `UBOGlobal.saturation` and `UBOGlobal.contrast` was not located in the inspected `HdPlugin.java` or the inspected UBO declaration. Do not claim the end-to-end Java-to-GPU data flow is fully traced until the actual property writes and upload call are located.

## Decision for this pass

No shader behavior was changed. No new color test was added. Changing saturation/contrast math before confirming the Java mapping, uniform layout and baseline build would be speculative. The existing neutral values (100% saturation and 100% contrast, corresponding to 1.0) must remain visually unchanged.

## Next safe steps

1. Inspect the job queue implementation and test setup around `GenericJob.queue()` and `waitForCompletion()`; fix the underlying stress-test NPE rather than disabling the test.
2. Locate the actual writes to `UBOGlobal.saturation` and `UBOGlobal.contrast`, and verify upload ordering.
3. Add a focused test for the config percentage-to-float mapping if a pure mapping helper exists or can be extracted without altering behavior.
4. Only then make a bounded rendering-only adjustment, preserve 1.0 neutral defaults, run full tests and assemble.
5. Capture an actual GPU before/after comparison before claiming a visible improvement.

No live RuneLite installation, game cache, or other project was changed.
