package io.homo.superresolution.common.presentation.capture;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class FrameInputExtentTest {
    @Test
    public void usesActualSrRenderAreaInsideOversizedShaderTextures() {
        var depth = FrameInputExtent.fromRenderArea(1280, 720, 2560, 1440);
        var motion = FrameInputExtent.fromRenderArea(1280, 720, 1920, 1080);
        assertEquals(new FrameInputExtent(1280, 720), depth);
        assertEquals(depth, motion);
    }

    @Test
    public void nativeResolutionInputIsNotArtificiallyReduced() {
        assertEquals(new FrameInputExtent(2560, 1440),
                FrameInputExtent.fromRenderArea(2560, 1440, 2560, 1440));
    }

    @Test
    public void preservesNonIntegerRenderScalesWithoutRoundingToAFixedRatio() {
        assertEquals(new FrameInputExtent(1506, 847),
                FrameInputExtent.fromRenderArea(1506, 847, 2560, 1440));
    }

    @Test
    public void rejectsInputsThatWouldReadOutsideTheSource() {
        assertThrows(IllegalArgumentException.class,
                () -> FrameInputExtent.fromRenderArea(1280, 720, 1279, 1440));
        assertThrows(IllegalArgumentException.class,
                () -> FrameInputExtent.fromRenderArea(1280, 720, 2560, 719));
        assertThrows(IllegalArgumentException.class,
                () -> FrameInputExtent.fromRenderArea(0, 720, 2560, 1440));
    }
}
