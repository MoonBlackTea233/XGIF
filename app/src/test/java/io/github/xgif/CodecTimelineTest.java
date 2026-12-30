package io.github.xgif;

import org.junit.Test;
import static org.junit.Assert.*;

public final class CodecTimelineTest {
    @Test public void infersFinalSampleInterval() throws Exception {
        var timeline = new CodecFrames.Timeline(0, 200_000, 3, 0, 10);
        assertEquals(300, timeline.timing.durationMs);
        assertEquals(2, timeline.target(2, 200_000));
    }

    @Test public void zeroTimestampsStillYieldMultipleSlots() throws Exception {
        var timeline = new CodecFrames.Timeline(0, 0, 3, 10, 10);
        assertEquals(300, timeline.timing.durationMs);
        for (int i = 0; i < 3; i++) assertEquals(i, timeline.target(i, 0));
        var brokenCodec = new CodecFrames.Timeline(300_000, 200_000, 3, 10, 10);
        assertEquals(2, brokenCodec.target(2, 0));
        assertEquals(0, brokenCodec.target(1, 20_000));
    }

    @Test public void respectsDurationLimitEvenWithoutMetadata() {
        assertThrows(VideoExporter.Problem.class, () ->
                new CodecFrames.Timeline(0, 0, 301, 10, 10));
    }
}
