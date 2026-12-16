package io.homo.superresolution.common.presentation.capture;

/** The upscaler's active input rectangle, which may be smaller than its backing texture. */
record FrameInputExtent(int width, int height) {
    static FrameInputExtent fromRenderArea(int renderWidth, int renderHeight,
                                          int textureWidth, int textureHeight) {
        if (renderWidth <= 0 || renderHeight <= 0
                || renderWidth > textureWidth || renderHeight > textureHeight) {
            throw new IllegalArgumentException("Capture render area " + renderWidth + "x" + renderHeight
                    + " does not fit input texture " + textureWidth + "x" + textureHeight);
        }
        // Validate the source rectangle independently of any requested capture output extent.
        return new FrameInputExtent(renderWidth, renderHeight);
    }
}
