# CI run 51900915441: completed failure analysis

Branch: `enhanced/prototype`
Commit tested: `1842629af711f14d956dfccbcc2ead3c75f277fb`
Workflow: Prototype build
Job: Compile and test (Java 11), job ID `160464011131`

## Actual CI result

The run is now completed with conclusion `failure`.

The job log confirms:
- `./gradlew --no-daemon clean test` ran.
- `compileJava`, `compileTestJava`, resource processing, and test class compilation succeeded.
- `JobSystemTests > testTasksWideParallel FAILED`.
- Gradle reports `java.lang.NullPointerException at JobSystemTests.java:121`.
- 20 tests completed, 1 failed.
- `:test` failed; `assemble` was skipped by the workflow.

The exact source expression at line 121 is:

```java
for (GenericJob task : tasks)
    task.waitForCompletion();
```

The available Gradle console log contains only the shortened failure location, not the exception message or full stack trace. The HTML/XML test report referenced by Gradle was not uploaded as a workflow artifact. Therefore this evidence identifies the failing expression but does not establish whether the null receiver is a list element or whether the NPE originates deeper inside `waitForCompletion()`.

## Reproduction and root-cause status

The GitHub Actions run is a reproduction of the failure in the CI environment. A local or isolated repeat has not been run in this session. The exact null dereference and root cause are not proven from the available log.

The source path inspected:
- `JobSystemTests.testTasksWideParallel`: creates and queues 1,000 jobs, then waits on each task and verifies completion.
- `GenericJob.build`: obtains a job from the generic-job pool, initializes its context/runnable, and resets release state.
- `Job.queue`: waits for any previous use, submits to the job system, and returns the same job.
- `Job.waitForCompletion`: awaits its handle and releases the handle after completion.
- `JobHandle.await`: uses the AQS completion signal and reference counter.
- `JobHandle.setCompleted`: signals completion and dispatches dependent work.
- `ConcurrentPool.acquire`: uses a synchronized deque poll, but the shared `created` counter is incremented outside synchronization.

The unsynchronized `created++` is a plausible concurrency concern, but it is not proven to cause the line-121 NPE. It is not changed. The stress test is not disabled or weakened.

## Color uniform upload ordering

The assignments are present in both rendering paths:
- `LegacyRenderer`: saturation and contrast are set at lines 1070-1071. Its global UBO upload calls occur later in the renderer flow (including lines 1135 and 1150).
- `ZoneRenderer`: saturation and contrast are set at lines 724-725, followed by `plugin.uboGlobal.upload()` at line 740.

`UniformBuffer.upload()` calls `preUpload()`, exits if no dirty range exists, binds the uniform buffer, uploads the dirty byte range with `glBufferSubData`, then clears the dirty range. The property setters mark their byte range dirty. This confirms the values are staged before the relevant upload calls in these code paths.

## Rendering-change decision

No color shader change or new color-grading test was committed in this pass. The current GLSL already applies saturation and contrast in HSV space, with neutral values of 1.0. Introducing an additional transform without a reproducible before/after render harness and a passing baseline would not be a verified improvement. Neutral output must remain unchanged.

## Next required evidence

1. Change CI to retain the Gradle test report as an artifact even when tests fail, then rerun the same unmodified stress test.
2. Capture the full XML stack trace and exception message.
3. Add temporary diagnostic assertions or a repeatable isolated test that identifies which object is null, without changing task scheduling semantics.
4. Fix only the proven cause and add a regression test.
5. Add a deterministic CPU-side color-transform test or a GPU screenshot comparison before changing shader math.
6. Run `clean test assemble` and retain test reports and assembled artifact.

No installed RuneLite files or other projects were modified.
