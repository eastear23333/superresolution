package io.homo.superresolution.common.presentation.vulkan;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class PresentQueueBudgetTest {
    @Test
    public void providerOptInLetsTwoHighMultiplierBatchesOverlapButNotThree() {
        PresentQueueBudget budget = new PresentQueueBudget(6, true);
        for (int images = 4; images <= 6; images++) {
            assertEquals(2, budget.capacity() / budget.weight(images));
        }
    }

    @Test
    public void lowMultipliersAndOtherProvidersKeepThePreviousDepth() {
        for (boolean overlap : new boolean[]{true, false}) {
            PresentQueueBudget budget = new PresentQueueBudget(6, overlap);
            for (int images = 1; images <= (overlap ? 3 : 6); images++) {
                assertEquals(6 / images, budget.capacity() / budget.weight(images));
            }
        }
    }
}
