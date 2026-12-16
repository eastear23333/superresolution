package io.homo.superresolution.common.lowlatency.nv;

import java.util.Arrays;
import java.util.concurrent.locks.LockSupport;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

/** Render-thread-owned adaptive limiter for providers that pace their own presentation. */
public final class HostAdaptiveFrameCap {
    private static final int WINDOW = 32;
    private static final int TRIM = 3;
    private static final long MAX_INTERVAL = 50_000_000L;
    private static final long PAUSE_INTERVAL = 250_000_000L;
    private static final long SPIN_INTERVAL = 200_000L;
    private static final long MAX_CORRECTION = 1_000_000L;
    private static final long CORRECTION_DIVISOR = 20;

    private final long[] periods = new long[WINDOW];
    private final LongSupplier clock;
    private final LongConsumer deadlineWaiter;
    private int samples;
    private long previousRelease;
    private boolean hasPreviousRelease;
    private long interval;
    private long outputDeadline;
    private int outputTarget;

    public HostAdaptiveFrameCap() {
        clock = System::nanoTime;
        deadlineWaiter = this::sleepUntil;
    }

    HostAdaptiveFrameCap(LongSupplier clock, LongConsumer deadlineWaiter) {
        this.clock = clock;
        this.deadlineWaiter = deadlineWaiter;
    }

    public void reset() {
        hasPreviousRelease = false;
        samples = 0;
        interval = 0;
        outputTarget = 0;
    }

    long deadlineNanos(long ready, long userInterval) {
        return deadlineNanos(ready, userInterval, false);
    }

    long deadlineNanos(long ready, long userInterval, boolean enforceUserLimit) {
        if (!hasPreviousRelease) {
            return ready;
        }
        // Measure before this frame's host sleep, but from the previous release. The
        // limiter cannot observe its own delay as a decline in rendering throughput.
        long elapsed = ready - previousRelease;
        if (elapsed <= 0 || elapsed >= PAUSE_INTERVAL) {
            reset();
            return ready;
        }
        if (enforceUserLimit && userInterval > 0) {
            return Math.max(ready, previousRelease + userInterval);
        }
        periods[samples++] = elapsed;
        if (samples == WINDOW) {
            Arrays.sort(periods);
            long sum = 0;
            for (int i = TRIM; i < WINDOW - TRIM; i++) {
                sum += periods[i];
            }
            interval = sum / (WINDOW - 2 * TRIM);
            samples = 0;
        }
        // The estimate includes time lost to Reflex or presentation backpressure. Never
        // enforce an old slow estimate as a cap: smooth only slightly early arrivals.
        long slack = interval - elapsed;
        long maxCorrection = Math.min(MAX_CORRECTION, elapsed / CORRECTION_DIVISOR);
        return userInterval > 0 || interval > MAX_INTERVAL || slack <= 0 || slack > maxCorrection
                ? ready : ready + slack;
    }

    void released(long now) {
        previousRelease = now;
        hasPreviousRelease = true;
    }

    void pace(long userInterval) {
        pace(userInterval, false);
    }

    public long pace(long userInterval, boolean enforceUserLimit) {
        long ready = clock.getAsLong();
        long deadline = deadlineNanos(ready, userInterval, enforceUserLimit);
        if (deadline > ready) {
            deadlineWaiter.accept(deadline);
        }
        long releasedAt = clock.getAsLong();
        released(releasedAt);
        return deadline > ready ? Math.max(0L, releasedAt - ready) : 0L;
    }

    /**
     * Charge the previous batch's images on a shared output timeline. Retain up to
     * one output interval of lateness so small overruns and sleep overshoot can be
     * recovered, rather than paying a full new interval from a late release.
     */
    public long paceOutputFrames(int count, int targetFps) {
        long ready = clock.getAsLong();
        if (targetFps != outputTarget || ready - outputDeadline >= PAUSE_INTERVAL) {
            outputTarget = targetFps;
            outputDeadline = ready;
            return 0;
        }
        long interval = (count * 1_000_000_000L + targetFps - 1) / targetFps;
        long credit = 1_000_000_000L / targetFps;
        outputDeadline = Math.max(ready - credit, outputDeadline + interval);
        if (outputDeadline <= ready) {
            return 0;
        }
        deadlineWaiter.accept(outputDeadline);
        return Math.max(0, clock.getAsLong() - ready);
    }

    private void sleepUntil(long deadline) {
        for (long remaining; (remaining = deadline - clock.getAsLong()) > 0
                && !Thread.currentThread().isInterrupted();) {
            if (remaining > SPIN_INTERVAL) {
                LockSupport.parkNanos(remaining - SPIN_INTERVAL);
            } else {
                Thread.onSpinWait();
            }
        }
    }
}
