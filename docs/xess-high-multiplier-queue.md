# XeSS X4–X6 presentation overlap

The async presenter originally charged up to six presentation images to its
queue, including the batch the presenter was pacing. Two X3 batches fit; two
X4, X5, or X6 batches did not. The worker awaited space before starting frame
generation, so the larger modes serialized generation with presentation.

`FrameGenerationProvider.allowsHighMultiplierPresentationOverlap()` opts into a
bounded policy: two high-multiplier batches may be live, while the old depths
for homogeneous X2/X3 and real-only traffic remain unchanged. GPU completion
between inference batches, swapchain acquire ownership, and capture-release
rules do not change. Only the XeSS provider opts in. The JVM flag
`-Dsuperresolution.disableHighMultiplierOverlap=true` is a control and rollback.

## Isolated game A/B, December 6, 2026

RTX 4060, 2488×1406, 1463×827 depth/MV inputs, CooperativeMatrix,
DLL(Intel) sorter, optional stabilization off. Both runs use the same JARs and
the same single-player save snapshot, with one 9-second trace per mode and
policy. This measures present calls, not physical display refreshes.

| Mode | Real FPS, old → overlap | Present calls/s, old → overlap | Queue median, old → overlap |
|---|---:|---:|---:|
| X4 | 19.93 → 36.25 | 79.71 → 145.00 | 47.21 ms → <0.01 ms |
| X5 | 17.67 → 30.71 | 88.36 → 154.86 | 54.97 ms → <0.01 ms |
| X6 | 15.46 → 23.72 | 92.73 → 143.76 | 63.21 ms → <0.01 ms |

Real enqueue to present-call return p95 was 227→62 ms at X4, 222→150 ms
at X5, and 238→270 ms at X6. The new queue does not remove all X6 stalls
and is not a latency guarantee; a deeper queue may trade tail latency for
throughput. It neither changes shader output nor reduces generation count.
