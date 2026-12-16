package io.homo.superresolution.common.presentation.vulkan;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class VulkanSwapchainBudgetTest {
    @Test
    public void acquisitionBudgetUsesTheSurfaceMinimum() {
        assertEquals(6, VulkanSwapchain.maxAcquiredImageCount(6, 1));
        assertEquals(5, VulkanSwapchain.maxAcquiredImageCount(6, 2));
        assertEquals(4, VulkanSwapchain.maxAcquiredImageCount(6, 3));
        assertEquals(1, VulkanSwapchain.maxAcquiredImageCount(6, 6));
    }

    @Test
    public void generatedBudgetReservesTheRealFrameAndCapsAtFive() {
        assertEquals(4, configuration(6, 2).maxGeneratedFrameCount());
        assertEquals(3, configuration(6, 3).maxGeneratedFrameCount());
        assertEquals(0, configuration(6, 6).maxGeneratedFrameCount());
        assertEquals(5, configuration(12, 2).maxGeneratedFrameCount());
    }

    @Test
    public void emptySwapchainHasNoAcquisitionOrGenerationBudget() {
        assertEquals(0, VulkanSwapchain.maxAcquiredImageCount(0, 1));
        assertEquals(0, configuration(0, 1).maxGeneratedFrameCount());
    }

    @Test
    public void workerBudgetAlwaysFitsTheAcquisitionBudget() {
        for (int surfaceMinimum = 1; surfaceMinimum <= 6; surfaceMinimum++) {
            for (int imageCount = surfaceMinimum; imageCount <= 12; imageCount++) {
                int acquiredBudget = VulkanSwapchain.maxAcquiredImageCount(imageCount, surfaceMinimum);
                int generatedBudget = configuration(imageCount, surfaceMinimum).maxGeneratedFrameCount();
                assertEquals(surfaceMinimum - 1, imageCount - acquiredBudget);
                assertTrue(generatedBudget + 1 <= acquiredBudget);
                assertEquals(Math.min(5, imageCount - surfaceMinimum), generatedBudget);
            }
        }
    }

    @Test
    public void configurationRetainsItsOwnSurfaceMinimumAcrossRecreation() {
        VulkanSwapchain.PresentationConfiguration previous = configuration(7, 2);
        VulkanSwapchain.PresentationConfiguration recreated = configuration(7, 4);
        assertEquals(5, previous.maxGeneratedFrameCount());
        assertEquals(3, recreated.maxGeneratedFrameCount());
        assertEquals(5, previous.maxGeneratedFrameCount());
    }

    private static VulkanSwapchain.PresentationConfiguration configuration(int imageCount, int surfaceMinimum) {
        return new VulkanSwapchain.PresentationConfiguration(
                1L, 1L, 1280, 720, 0, imageCount, surfaceMinimum, imageCount > 0);
    }
}
