package io.homo.superresolution.common.presentation.vulkan;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.LongByReference;
import com.sun.jna.win32.StdCallLibrary;

/** One auto-reset waitable timer per present worker; no process-wide timer resolution change. */
final class WindowsPresentTimer implements AutoCloseable {
    private static final int HIGH_RESOLUTION = 0x00000002;
    private static final int TIMER_MODIFY_STATE = 0x00000002;
    private static final int SYNCHRONIZE = 0x00100000;
    private static final int WAIT_OBJECT_0 = 0;
    private final Kernel32 kernel;
    private final Pointer handle;
    private final LongByReference relativeDueTime = new LongByReference();

    private WindowsPresentTimer(Kernel32 kernel, Pointer handle) {
        this.kernel = kernel;
        this.handle = handle;
    }

    static WindowsPresentTimer tryCreate() {
        if (!System.getProperty("os.name", "").startsWith("Windows")
                || Boolean.getBoolean("superresolution.disableHighResolutionPresentTimer")) {
            return null;
        }
        try {
            Kernel32 kernel = Native.load("kernel32", Kernel32.class);
            Pointer handle = kernel.CreateWaitableTimerExW(null, null, HIGH_RESOLUTION,
                    TIMER_MODIFY_STATE | SYNCHRONIZE);
            return handle == null ? null : new WindowsPresentTimer(kernel, handle);
        } catch (LinkageError | RuntimeException unavailable) {
            return null;
        }
    }

    boolean parkNanos(long nanos) {
        // SetWaitableTimer expects negative relative times in 100 ns units.
        relativeDueTime.setValue(-Math.max(1L, nanos / 100L));
        // Bound the kernel wait even if the timer is unexpectedly not signaled.
        int timeoutMillis = (int) Math.min(Integer.MAX_VALUE, nanos / 1_000_000L + 20L);
        return kernel.SetWaitableTimer(handle, relativeDueTime, 0, null, null, false)
                && kernel.WaitForSingleObject(handle, timeoutMillis) == WAIT_OBJECT_0;
    }

    @Override
    public void close() {
        kernel.CloseHandle(handle);
    }

    public interface Kernel32 extends StdCallLibrary {
        Pointer CreateWaitableTimerExW(Pointer attributes, Pointer name, int flags, int access);
        boolean SetWaitableTimer(Pointer timer, LongByReference dueTime, int periodMillis,
                                 Pointer completion, Pointer context, boolean resume);
        int WaitForSingleObject(Pointer handle, int timeoutMillis);
        boolean CloseHandle(Pointer handle);
    }
}
