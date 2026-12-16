package io.homo.superresolution.common.presentation.vulkan;

record PresentQueueBudget(int imagesPerBatchLimit, boolean overlapHighMultipliers) {
    int capacity() {
        return overlapHighMultipliers ? 2 * imagesPerBatchLimit : imagesPerBatchLimit;
    }

    int weight(int images) {
        // Preserve the former image budget for X2/X3. Larger groups each
        // cost half of the queue so one may record while one is presenting.
        return overlapHighMultipliers ? Math.min(2 * images, imagesPerBatchLimit) : images;
    }
}
