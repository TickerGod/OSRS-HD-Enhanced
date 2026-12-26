# Job-system stress failure: deeper inspection

## Observed failure

The baseline run at commit `0f0dd3cee98d65ceb8a0dc7edfb420c11da89a6a` failed during `JobSystemTests.testTasksWideParallel`, reporting a NullPointerException at the loop that calls `task.waitForCompletion()`. The workflow was subsequently cancelled and the assemble task was skipped.

## Code inspected

- `JobSystemTests.testTasksWideParallel` builds 1,000 `GenericJob` instances, queues each, then waits for each task.
- `GenericJob.build` obtains objects from a shared `ConcurrentPool`.
- `ConcurrentPool.acquire` calls a synchronized `poll()`, but increments the shared `created` counter outside synchronization.
- `Job.queue` waits on any prior handle, then calls `JobSystem.queue`.
- `JobSystem.queue` assigns a pooled `JobHandle` and queues it.
- `Job.waitForCompletion` delegates to `JobHandle.await`, then releases the handle when completion is observed.
- `JobHandle.release` clears `item.handle`, clears its item and recycles the handle after its reference count reaches zero.

## Assessment

The test's null dereference is at the task reference used in the wait loop. The source shows a possible concurrency weakness in `ConcurrentPool.created`: the unbounded pool's created count is incremented without synchronization, even though acquisitions can occur concurrently. However, that observation alone does not prove it caused a null task in this failure.

A second lifecycle area requiring investigation is the relationship between pooled `GenericJob` objects and pooled `JobHandle` references while concurrent workers complete tasks. The current logs identify the failing line but do not provide a heap dump or enough state to prove a specific race.

## No speculative fix applied

No test was disabled, weakened, or reordered. No synchronization or pooling behavior was changed without a reproducer, because a guessed concurrency patch could introduce deadlocks or regressions in the renderer's background job system.

## Color uniform trace status

The shader-side properties are confirmed:
- `UBOGlobal.saturation` and `UBOGlobal.contrast` are float properties.
- `uniforms/global.glsl` declares matching members in the same order.
- `applyColorAdjustments` reads both values and uses neutral 1.0 values.

The Java writes into these properties were not found in the inspected `HdPlugin.java`; the exact owner/update path remains unresolved. No rendering adjustment or color-math test was added because that would not be meaningful until the config-to-UBO mapping is located.

## Next evidence needed

1. Re-run the existing stress test in isolation repeatedly with test JVM diagnostics enabled, preserving the original assertions.
2. Capture the actual failing task index and object identity at the failure point without changing scheduling semantics.
3. Trace all writes to `uboGlobal.saturation` and `uboGlobal.contrast` across the full source tree and identify the upload boundary.
4. Only patch the proven root cause; then run the full suite and `assemble`.
