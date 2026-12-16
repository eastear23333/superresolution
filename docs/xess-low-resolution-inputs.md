# XeSS model and auxiliary-input selection

## User settings

The inference choices are Auto, CUDA, CooperativeMatrix and DP4A. Auto keeps the
existing Vulkan routing (CooperativeMatrix when supported, otherwise DP4A), and
does not select CUDA or the pruned model.

`use_sparse_model` is a separate boolean, false by default. It is enabled only
when CUDA is explicitly selected and the DLL's CUDA Sparse probe succeeds
(supported RTX 30-series or newer devices). It selects the supplied pruned INT8
model, not a lossless compression of the original weights. Image quality may
decrease. Unsupported devices/backends show the option disabled and use the
original model. Legacy `cuda_dense` and `cuda_sparse` backend IDs migrate to
`cuda`, preserving their model choice unless an explicit boolean already exists.

`low_resolution_inputs` uses SR's **original pre-upscale** depth and motion
inputs, with an extent determined by the current SR render scale. It does not
manufacture smaller inputs by downsampling. Image quality may decrease. When
the sparse model is selected, this option shows off/disabled, and runtime capture
forces output-sized auxiliary inputs even if the saved preference is true.
The saved preference is retained for returning to the original model.
Backend, model and input-resolution changes require restarting the game.

For example, the CUDA sparse selection is saved as:

```properties
inference_backend=cuda
use_sparse_model=true
low_resolution_inputs=true
```

The last line is a retained preference, not the effective state: sparse-model
capture overrides it to false. UI switches with live value suppliers refresh
without firing save events, so switching backend/model immediately updates both
the displayed effective state and availability without erasing that preference.

## Capture and units

The active source rectangle comes from the algorithm dispatch's `renderWidth`
and `renderHeight`. Shader packs may allocate larger backing textures; capture
uses only the rectangle supplied to SR. Depth and motion share that rectangle.
The work mode's motion preprocessing hook is applied once.

With low-resolution inputs enabled, capture copies integer `texelFetch`
coordinates without resampling. Matching processed Vulkan upscaler inputs may
be borrowed with their existing ready/release synchronization. Other paths copy
into the capture ring's own textures with the same release handshake.

With the option off, including sparse-model mode, capture expands the active
rectangle to the output extent using point sampling on the same grid for depth
and motion. This avoids mixing surface values at discontinuities, but **cannot
reconstruct detail missing from the original SR render inputs**. It does not
undo pruning-related model quality loss. Color, HUD-less color and generated
outputs always retain the output resolution.

Normalized UV motion retains its displacement magnitude. Both CUDA constructors
use their UV entry points and declare the actual auxiliary-input extent. Jitter
starts in SR render-grid pixels and is scaled to the captured input grid.
Changing dimensions recreates the graph/session and resets history. Existing
providers, including DLSS, opt out of these capture preferences by default.

If SR is disabled or renders at output resolution, enabling low-resolution
inputs leaves the inputs full-size: there is no artificial reduction.

Intel's local XeSS FG guide (`xess/doc/xess_fg_developer_guide_english.md`,
"Frame Inputs" and "Motion Vectors") recommends inputs to the Super Sampling
or TAAU pass, with matching depth and motion extents. Low-resolution motion is
not pre-dilated. The sparse-model exclusion is this integration's quality policy,
not a new restriction on the SDK's low-level ABI.

## Validation

Configuration tests cover legacy migration, CUDA/probe gating and the mandatory
sparse-model override. Capture tests cover oversized backing textures, native
resolution, arbitrary render scales and invalid source extents. The capture
shader is also compiled for depth and motion formats. Build/startup checks do
not establish fast-camera image quality; pruning quality loss remains a stated
tradeoff of the optional model.

On December 13, 2026, the 26.1 Fabric pair built successfully: SR had 43 test
cases (42 passed, one existing timing test skipped), and all 21 Wisteria tests
passed. Three capture shader variants (R32F depth, RG16F motion, RGBA16F motion
with the preprocessing hook) compiled and passed SPIR-V validation.

Bloom and Boom runtime checks at X6 used an actual 2560×1410 output viewport
(the requested 2560×1440 window loses 30 pixels to window decoration):

| CUDA model | Saved low-resolution preference | Effective inputs | Result |
|---|---|---|---|
| Pruned sparse | true | 2560×1410 | Sparse constructor, normal exit |
| Original | true | 1484×817 | Original constructor, normal exit |
| Original | false | 2560×1410 | Original constructor, normal exit |

None of these runs logged an XeSS dispatch failure or fallback to Vulkan. These
checks validate routing and input sizes, not recovery of pruned-model quality.
An additional X2 CooperativeMatrix run retained `use_sparse_model=true` in the
settings: it correctly used the original model with 1484×817 auxiliary inputs,
did not create a CUDA session, and exited normally. Test-only settings were
restored, and both deployment directories were hash-checked against the builds.
