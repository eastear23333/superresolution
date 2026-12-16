package io.homo.superresolution.common.lowlatency.nv;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.assertEquals;

public class HostAdaptiveFrameCapTest {
    private static final long MS = 1_000_000L;

    @Test
    public void mixedCountsRecoverTimeLostOnAnOverBudgetRealFrame() {
        AtomicLong clock = new AtomicLong(MS);
        var cap = new HostAdaptiveFrameCap(clock::get, clock::set);
        cap.paceOutputFrames(1, 100);
        clock.addAndGet(15 * MS);
        assertEquals(0, cap.paceOutputFrames(1, 100));
        clock.addAndGet(8 * MS);
        assertEquals(7 * MS, cap.paceOutputFrames(2, 100));
        assertEquals(31 * MS, clock.get());
    }

    @Test
    public void outputCapDoesNotAccumulateUnboundedCreditOrKeepAnOldTarget() {
        AtomicLong clock = new AtomicLong(MS);
        var cap = new HostAdaptiveFrameCap(clock::get, clock::set);
        cap.paceOutputFrames(1, 100);
        clock.addAndGet(90 * MS);
        assertEquals(0, cap.paceOutputFrames(1, 100));
        clock.addAndGet(4 * MS);
        assertEquals(6 * MS, cap.paceOutputFrames(2, 100));
        assertEquals(0, cap.paceOutputFrames(2, 50));
        clock.addAndGet(350 * MS);
        assertEquals(0, cap.paceOutputFrames(2, 50));
        clock.addAndGet(8 * MS);
        assertEquals(12 * MS, cap.paceOutputFrames(1, 50));
    }

    @Test
    public void explicitLimitReportsOnlyTheWaitAndIncludesSleepOvershoot() {
        AtomicLong clock = new AtomicLong(MS);
        var cap = new HostAdaptiveFrameCap(clock::get, deadline -> clock.set(deadline + MS));
        assertEquals(0, cap.pace(30 * MS, true));
        clock.addAndGet(8 * MS);
        assertEquals(23 * MS, cap.pace(30 * MS, true));
        assertEquals(32 * MS, clock.get());
        clock.addAndGet(40 * MS);
        assertEquals(0, cap.pace(30 * MS, true));
        assertEquals(72 * MS, clock.get());
    }

    @Test
    public void explicitLimitUsesTheCurrentCountBudgetAfterSlowToFastRecovery() {
        AtomicLong clock = new AtomicLong(MS);
        var cap = new HostAdaptiveFrameCap(clock::get, clock::set);
        cap.pace(50 * MS, true);
        clock.addAndGet(60 * MS);
        assertEquals(0, cap.pace(50 * MS, true));
        clock.addAndGet(8 * MS);
        assertEquals(42 * MS, cap.pace(50 * MS, true));
        clock.addAndGet(8 * MS);
        assertEquals(12 * MS, cap.pace(20 * MS, true));
        clock.addAndGet(8 * MS);
        assertEquals(32 * MS, cap.pace(40 * MS, true));
    }

    @Test
    public void explicitLimitResetsOnARealClockPause() {
        AtomicLong clock = new AtomicLong(MS);
        var cap = new HostAdaptiveFrameCap(clock::get, clock::set);
        cap.pace(30 * MS, true);
        clock.addAndGet(350 * MS);
        assertEquals(0, cap.pace(30 * MS, true));
        clock.addAndGet(8 * MS);
        assertEquals(22 * MS, cap.pace(30 * MS, true));
        cap.reset();
        clock.addAndGet(8 * MS);
        assertEquals(0, cap.pace(30 * MS, true));
    }

    @Test
    public void fixedCountAndOtherProvidersKeepDelegatingFiniteCapsToTheDriver() {
        AtomicLong clock = new AtomicLong(MS);
        var cap = new HostAdaptiveFrameCap(clock::get, clock::set);
        cap.pace(30 * MS);
        clock.addAndGet(8 * MS);
        cap.pace(30 * MS);
        assertEquals(9 * MS, clock.get());
    }

    @Test
    public void aSlowWindowMustNotThrottleARecoveredFastFrame() {
        var cap = new HostAdaptiveFrameCap();
        long time = MS;
        cap.released(time);
        for (int i = 0; i < 32; ++i) {
            time += 40 * MS;
            cap.deadlineNanos(time, 0);
            cap.released(time);
        }
        long ready = time + 20 * MS;
        assertEquals(ready, cap.deadlineNanos(ready, 0));
        for (int i = 0; i < 64; ++i) {
            time = ready;
            cap.released(time);
            ready = time + 20 * MS;
            assertEquals(ready, cap.deadlineNanos(ready, 0));
        }
        assertEquals(time + 20 * MS, cap.deadlineNanos(time + 19_600_000L, 0));
    }

    @Test
    public void trimsSmallEarlyArrivalsWithoutAddingHeadroomToSteadyFrames() {
        var cap = new HostAdaptiveFrameCap();
        long time = MS;
        cap.released(time);
        for (int i = 0; i < 32; ++i) {
            time += 25 * MS;
            cap.deadlineNanos(time, 0);
            cap.released(time);
        }
        assertEquals(time + 25 * MS, cap.deadlineNanos(time + 24_500_000L, 0));
        assertEquals(time + 25 * MS, cap.deadlineNanos(time + 25 * MS, 0));
        assertEquals(time + 24_500_000L, cap.deadlineNanos(time + 24_500_000L, 20 * MS));
    }

    @Test
    public void slackMustBeSmallEvenAtHighNativeFrameRates() {
        var cap = new HostAdaptiveFrameCap();
        long time = MS;
        cap.released(time);
        for (int i = 0; i < 32; ++i) {
            time += 5 * MS;
            cap.deadlineNanos(time, 0);
            cap.released(time);
        }
        assertEquals(time + 5 * MS, cap.deadlineNanos(time + 4_875_000L, 0));
        assertEquals(time + 4_500_000L, cap.deadlineNanos(time + 4_500_000L, 0));
    }

    @Test
    public void hostSleepCannotInflateTheMeasuredPeriod() {
        var cap = new HostAdaptiveFrameCap();
        long time = MS;
        cap.released(time);
        for (int i = 0; i < 120; ++i) {
            long ready = time + ((i < 32 || i % 2 == 0) ? 25 * MS : 24_750_000L);
            time = cap.deadlineNanos(ready, 0);
            cap.released(time);
        }
        assertEquals(time + 25 * MS, cap.deadlineNanos(time + 25 * MS, 0));
    }

    @Test
    public void hitchIsTrimmedAndSlowScenesDisableAdditionalWait() {
        var cap = new HostAdaptiveFrameCap();
        long time = MS;
        cap.released(time);
        for (int i = 0; i < 64; ++i) {
            long ready = time + (i == 20 || i == 53 ? 150 : 25) * MS;
            time = Math.max(ready, cap.deadlineNanos(ready, 0));
            cap.released(time);
        }
        assertEquals(time + 25 * MS, cap.deadlineNanos(time + 24_600_000L, 0));
        for (int i = 0; i < 64; ++i) {
            time += 70 * MS;
            assertEquals(time, cap.deadlineNanos(time, 0));
            cap.released(time);
        }
        assertEquals(time + 25 * MS, cap.deadlineNanos(time + 25 * MS, 0));
    }

    @Test
    public void userLimitWinsAndPauseOrResetClearsTheEstimate() {
        var cap = new HostAdaptiveFrameCap();
        long time = MS;
        cap.released(time);
        for (int i = 0; i < 65; ++i) {
            time += 25 * MS;
            assertEquals(time, cap.deadlineNanos(time, 30 * MS));
            cap.released(time);
        }
        time += 350 * MS;
        assertEquals(time, cap.deadlineNanos(time, 0));
        cap.released(time);
        assertEquals(time + 5 * MS, cap.deadlineNanos(time + 5 * MS, 0));
        cap.reset();
        assertEquals(time + 6 * MS, cap.deadlineNanos(time + 6 * MS, 0));
    }

    @Test
    public void aFasterSceneCanRecoverWithoutProbingThroughOldSleep() {
        var cap = new HostAdaptiveFrameCap();
        long time = MS;
        cap.released(time);
        for (int i = 0; i < 128; ++i) {
            long ready = time + (i < 64 ? 30 : 18) * MS;
            time = Math.max(ready, cap.deadlineNanos(ready, 0));
            cap.released(time);
        }
        assertEquals(time + 18 * MS, cap.deadlineNanos(time + 17_500_000L, 0));
    }
}
