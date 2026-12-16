# XeSS Mod frame sorter

## Dynamic XeSS Auto target scheduling, December 13, 2026

Selecting Auto for XeSS resolves each real-frame snapshot to OFF or X2–X6. The target
is configurable only for XeSS Auto, with a 10–480 FPS slider in 10 FPS steps.
Its default is the highest supported refresh rate of the monitor containing most
of the window, bounded to 10–480 FPS; a failed refresh query uses 60 Hz. A finite
user FPS limit can lower the effective target.

Auto estimates the real-frame interval with a 1/16 exponential smoothing factor.
It converts the target and that interval into a desired number of total output
images per real frame, bounded by the available OFF–X6 range. It then selects only
the two adjacent output counts around that demand. A fractional frame-budget
accumulator distributes the higher count over time: demand between OFF and X2
produces occasional X2 batches among OFF batches; demand between X2 and X3
similarly alternates those neighboring modes. The accumulator compares target
frames budgeted over elapsed wall time with frames requested and corrects for
any difference between requested and actually submitted generated frames.
This lets the mix follow measured cadence without fixed FPS thresholds or a
hard-coded transition point. A single long interval is limited to twice the
smoothed period for cadence estimation, the accumulated correction is bounded,
and a pause of 250 ms or more restarts selection at X2.

For a finite FPS limit and the native Vulkan Reflex provider, XeSS Auto uses
an explicit host cap based on the latest submitted multiplier. The Reflex driver
keeps its low-latency mode with a zero minimum interval. The selector includes
host-cap waiting in the elapsed wall time, so output pacing contributes to the
same frame budget as rendering and queue delays.

Auto requests capacity for five generated images in the swapchain and output pool.
The worker bounds each dynamic batch by the actual image count minus the
surface's minimum image count, reserving one acquisition for the real image.
Queue reservation uses the same bound. The worker reports the actual submitted
count, including zero for real-only fallback, to the provider's runtime limiter
feedback. This prevents unsupported surface capacity from throttling real frames
at a multiplier that was requested but could not be produced.
Each lease exposes only its actual output prefix. Both sorter modes carry that
count and their per-batch timing through presentation. The cadence opt-in
preserves the real-frame boundary across count changes and allows bounded
per-image catch-up when a successor is queued. The DLL-offset path applies the
same quarter-interval catch-up within a queued batch. This prevents presenter
backpressure from inflating its own measured production period. CUDA Dense and
Sparse reserve capacity once and select prebuilt count-specific plans after the previous consumers
complete. Inference history survives count changes.

The provider resolves Auto in its own capture hook. Shared
`FrameGenerationMode.AUTO` and other providers' capture hooks retain their
existing behavior.

The exit regression in the December 12 report came from NanoVG teardown after
the OpenGL window closed. `Minecraft.close` now releases NanoVG at HEAD on
26.1.2 as well, while the rendering context is still current. Later cleanup
observes the released context.

### December 12 regression results

The 26.1 Fabric build was exercised in the Bloom and Boom instance on RTX 4060,
using a disposable copy of its existing world and restoring the original settings
after each run. Each capture recorded 25 seconds after loading. All six
unlimited-FPS runs reached normal exit with process code 0. MaterialUI initializes
NanoVG during startup, so these exits exercise the reordered native cleanup.

| Backend and sorter | Window extent | Real FPS | Present calls/s |
|---|---:|---:|---:|
| CUDA Sparse, DLL before per-image backlog correction | 1280×720 | 10.36 | 60.98 |
| CUDA Sparse, DLL after correction | 1280×720 | 127.93 | 259.34 |
| CUDA Sparse, Mod | 1280×720 | 129.35 | 260.06 |
| CooperativeMatrix, Mod | 1280×720 | 113.69 | 227.46 |
| CooperativeMatrix, DLL | 2560×1410 | 48.12 | 98.00 |
| DP4A, Mod | 2560×1410 | 46.20 | 93.87 |

The DLL regression showed generated counts 3, 2 and 1 during load recovery.
Only one CUDA graph was created at capacity five. These are sequential smoke
captures with loading and shader warmup effects, and the desktop adjusted the
requested 2560×1440 window to 2560×1410. Present calls count host submissions.
Visual artifact inspection and long-duration multi-GPU coverage are pending.

With a finite 60 FPS limit and stabilization enabled, the final 1280×720 CUDA
Sparse/DLL capture produced 28.94 real FPS and 58.92 present calls/s, settled
at X2, and exited with code 0. The 2560×1410 Sparse/Mod run at the same cap
and stabilization setting produced 29.21 real FPS and 58.90 present calls/s,
also settled at X2 and exited with code 0. Both traces retained their
`host_frame_cap` samples for inspecting the explicit wait. Original multiplier
X2, Sparse backend and DLL sorter settings were restored byte for byte after
testing. Long-duration load transitions still need broader coverage.

Final 26.1 Fabric deployment SHA256 values are recorded below.

| Artifact | SHA256 |
|---|---|
| Super Resolution | `b1c2570826a83d9989b0a47d8f98796df01cbf93307d46d1e0e3e16a353d2ba6` |
| Wisteria | `6f2e50721f063e8fd72ca07f6dca09ec93d127b8c946d18bfd4ae86844463e42` |
| Embedded XeSS DLL | `34f5e44ece488a7d27e99c5467c716a19145ae77b1c8a44cf357358bac61b25b` |

Both JARs were copied to the instance's `mods` directory and Desktop `jars`.
The SDK Release build, five CTest tests, three CUDA ABI checks, dynamic CUDA
Dense/Sparse phase parity, the 1,029-file asset manifest and 389 embedded
resources were verified. SR completed 35 tests with one opt-in Windows timing
test skipped. Wisteria completed 14 tests.

A separate 96-group SDK smoke at exact 2560×1440 with full-size R32F inputs
measured CooperativeMatrix X2 at 5.834 GPU ms/group and 6.243 wall ms/group.
Those spans cover graph execution and the synchronous harness respectively.
The requested sub-5.8 ms target remains open at these boundaries.

The UI label changed from **Wisteria** to **Mod**. The persisted
`frame_sorter=integration` and the SDK mode ID are unchanged. Use **Mod**
for the same host-managed FIFO, swapchain, and pacing path as Wisteria
NVNGX: generated outputs in increasing phase order, followed by the real
frame. The DLL (Intel) option still supplies its own relative deadlines.

The host estimated frame cadence from real-frame production. When its own
presentation queue saturated, that sample included the presenter's delays.
The old host pacer only applied catch-up at a batch boundary; this could sustain
a long queue and slow cadence even when the GPU images were already ready.

For XeSS Mod output only, a queued successor now shortens each pending
host-paced interval by up to one quarter. No successor means normal cadence;
late GPU readiness still reanchors the interval, and FIFO order, frame count
and completion/lease rules are unchanged. An auto-reset high-resolution
waitable timer reduces Windows timer rounding on the present thread; if it
is unavailable, the original Java wait is used. Neither mode needs Reflex
to be enabled just to generate or order frames.

Diagnostic JVM flags:

- `-Dwisteria.disableXeSSModPacingBacklogDrain=true`: A/B against the old
  host catch-up policy while retaining the new timer.
- `-Dsuperresolution.disableHighResolutionPresentTimer=true`: use the
  former Java park/final-spin timer.

## Isolated game traces, December 6, 2026

RTX 4060, 2488×1406, 1463×827 depth/motion inputs, CooperativeMatrix,
same DLL and save snapshot, 9 seconds per trace. FPS refers to produced
real frames; present calls are not a physical scanout count.

| Policy | Real FPS | Present calls/s | Real enqueue → present return p95 |
|---|---:|---:|---:|
| Old Mod, 2× | 16.95 | 33.90 | 311 ms |
| New Mod, 2× | 48.31 | 96.39 | 45 ms |
| Old Mod, 6× | 10.17 | 60.99 | 414 ms |
| New Mod, 6× | 29.00 | 173.88 | 57 ms |
| New Mod, 6×, stabilization on | 28.66 | 172.08 | 56 ms |

NVNGX 2× without stabilization retained the same host policy: 37.32 FPS
before and 37.73 FPS with only the timer change. The timer alone did not fix
XeSS Mod (19.29 FPS at 2×, 6.41 FPS at 6×); the backlog rule is necessary.
These measurements are not a guarantee for other scenes or display modes.

The final JARs (including the independent D42 Vulkan weight-load optimization)
also ran at 38.10 real FPS / 152.39 presents/s at 4×, and 28.80 real FPS /
172.82 presents/s at 6×, with stabilization off.
