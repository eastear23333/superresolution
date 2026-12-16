package io.homo.superresolution.common.gui.options;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.junit.Assert.*;

public class BooleanSwitchOptionEntryTest {
    // Exercise the real refresh logic without creating widgets or an OpenGL context.
    private static final class Entry extends BooleanSwitchOptionEntry {
        int updates;

        Entry(boolean initial) { super(null, initial); }

        @Override
        public void setCurrentValue(boolean next) {
            value = next;
            updates++;
        }

        boolean displayed() { return value; }
    }

    @Test
    public void dependentSwitchFollowsEffectiveValueAndRestoresStoredPreference() {
        var sparse = new AtomicBoolean(false);
        var entry = new Entry(true);
        entry.setValueSupplier(() -> !sparse.get());
        sparse.set(true);
        entry.refreshValueFromSupplier();
        assertFalse(entry.displayed());
        sparse.set(false);
        entry.refreshValueFromSupplier();
        assertTrue(entry.displayed());
    }

    @Test
    public void refreshDoesNotSaveOrOverwriteTheUserPreference() {
        var writes = new AtomicInteger();
        var entry = new Entry(true);
        entry.setSaveConsumer((Consumer<Boolean>) value -> writes.incrementAndGet());
        entry.setValueSupplier(() -> false);
        entry.refreshValueFromSupplier();
        entry.refreshValueFromSupplier();
        assertEquals(0, writes.get());
        assertEquals(1, entry.updates);
    }

    @Test
    public void ordinarySwitchWithoutSupplierKeepsItsCurrentValue() {
        var entry = new Entry(true);
        entry.refreshValueFromSupplier();
        assertTrue(entry.displayed());
        assertEquals(0, entry.updates);
    }
}
