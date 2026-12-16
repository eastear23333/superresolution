package io.homo.superresolution.common.presentation.vulkan;

import org.junit.Test;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

public class PresentPacerDeadlineTest {
    @Test
    public void variableCountsPreserveThePendingRealFrameBoundaryWhenOptedIn() {
        AtomicLong clock = new AtomicLong(100_000_000L);
        PresentPacer pacer = new PresentPacer(clock::get, clock::set);
        pacer.beginPresentFrameBatch(true, true, 1, 10_000_000L, true);
        pacer.sleepAtPresentGeneratedFrame();
        pacer.endPresentFrame();
        pacer.sleepAtPresentRealFrame();
        pacer.endPresentFrame();
        pacer.beginPresentFrameBatch(false, true, 5, 4_000_000L, true);
        pacer.sleepAtPresentGeneratedFrame();
        assertEquals(113_500_000L, clock.get());
    }

    @Test
    public void providerBatchesKeepAnIntervalAfterThePreviousRealImage() {
        AtomicLong clock = new AtomicLong(100_000_000L);
        PresentPacer pacer = new PresentPacer(clock::get, clock::set);
        assertEquals(100_000_000L, pacer.providerTimelineStart(10_000_000L, true, false));
        pacer.providerRealPresented(true);
        assertEquals(104_000_000L, pacer.providerTimelineStart(4_000_000L, true, false));
        assertEquals(103_000_000L, pacer.providerTimelineStart(4_000_000L, true, true));
        clock.set(107_000_000L);
        assertEquals(107_000_000L, pacer.providerTimelineStart(4_000_000L, true, false));
        pacer.reset();
        assertEquals(107_000_000L, pacer.providerTimelineStart(4_000_000L, true, false));
    }

    @Test
    public void providerTimelineDrainsEveryQueuedPhaseAndResetsForTheNextBatch() {
        AtomicLong clock = new AtomicLong(100_000_000L);
        PresentPacer pacer = new PresentPacer(clock::get, clock::set);
        long start = pacer.providerTimelineStart(4_000_000L, true, true);
        for (int phase = 0; phase <= 5; phase++) {
            long deadline = pacer.providerTimelineDeadline(start, phase * 4_000_000L, 4_000_000L, true);
            assertEquals(100_000_000L + phase * 3_000_000L, deadline);
            clock.set(deadline + 600_000L);
        }
        pacer.providerRealPresented(true);
        start = pacer.providerTimelineStart(10_000_000L, true, false);
        assertEquals(start + 10_000_000L,
                pacer.providerTimelineDeadline(start, 10_000_000L, 10_000_000L, false));
    }

    @Test
    public void aQueuedSuccessorShortensThePendingIntervalWithoutSkippingIt() {
        AtomicLong clock = new AtomicLong(100_000_000L);
        PresentPacer pacer = new PresentPacer(clock::get, clock::set);
        pacer.beginPresentFrameBatch(true, true, 1, 20_000_000L);
        pacer.sleepAtPresentGeneratedFrame();
        pacer.endPresentFrame();

        pacer.sleepAtPresentRealFrame(true);
        assertEquals(115_000_000L, clock.get());

        pacer.endPresentFrame();
        pacer.sleepAtPresentRealFrame(false);
        assertEquals(135_000_000L, clock.get());
    }

    @Test
    public void lateGpuCompletionReanchorsTheFollowingIntervalEvenWhenDraining() {
        AtomicLong clock = new AtomicLong(100_000_000L);
        PresentPacer pacer = new PresentPacer(clock::get, clock::set);
        pacer.beginPresentFrameBatch(true, true, 2, 20_000_000L);
        pacer.sleepAtPresentGeneratedFrame();
        pacer.endPresentFrame();

        clock.set(135_000_000L);
        pacer.imageReady();
        pacer.sleepAtPresentGeneratedFrame(true);
        assertEquals(135_000_000L, clock.get());
        pacer.endPresentFrame();
        pacer.sleepAtPresentRealFrame(true);
        assertEquals(150_000_000L, clock.get());
    }

    @Test
    public void windowsPacerDoesNotRoundMostSubMillisecondDeadlinesUpToATick() {
        assumeTrue(System.getProperty("os.name").startsWith("Windows"));
        // Run only on a real Windows timing-test host, not by default in shared CI.
        assumeTrue(Boolean.getBoolean("superresolution.testWindowsPresentTimer"));
        PresentPacer pacer = new PresentPacer(System::nanoTime);
        double[] overshootMillis = new double[41];
        try {
            for (int i = -10; i < overshootMillis.length; ++i) {
                long deadline = System.nanoTime() + 650_000L;
                pacer.awaitPresentationDeadline(deadline);
                long lateBy = System.nanoTime() - deadline;
                assertTrue("present deadline must not return early", lateBy >= 0);
                if (i >= 0) {
                    overshootMillis[i] = lateBy / 1_000_000.0;
                }
            }
        } finally {
            pacer.closePresentationTimer();
        }
        Arrays.sort(overshootMillis);
        double median = overshootMillis[overshootMillis.length / 2];
        assertTrue("median overshoot was " + median + " ms", median < 0.50);
    }
}
