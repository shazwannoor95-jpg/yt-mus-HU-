// SPDX-License-Identifier: GPL-3.0-only
package my.ytmhu;

import static org.junit.Assert.assertEquals;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.Test;

public final class LocalAudioControlsTest {
    @Test public void silenceDetectionUsesBothChannelsAndPreservesTheLeadIn() {
        LocalSilenceScan.Window scan = new LocalSilenceScan.Window(8000, 2, -60);
        assertEquals(-1, scan.inspect(pcm(2400, 0), 0));
        assertEquals(220, scan.inspect(pcm(1, 500), 300_000));
        assertEquals(0, new LocalSilenceScan.Window(8000, 2, -60).inspect(pcm(1, 500), 0));
    }

    @Test public void discontinuousOrEntirelySilentInputDoesNotSeek() {
        LocalSilenceScan.Window scan = new LocalSilenceScan.Window(8000, 2, -60);
        assertEquals(0, scan.inspect(pcm(1, 0), 61_000));
        assertEquals(0, new LocalSilenceScan.Window(8000, 2, -60).inspect(pcm(12_100, 0), 0));
    }

    @Test public void preampIsBoundedAndPitchDoesNotNeedATempoChange() {
        assertEquals(1f, PlaybackTuning.preampGain(0, 6), 0f);
        assertEquals(0.501f, PlaybackTuning.preampGain(9, 3), 0.001f);
        assertEquals(0.251f, PlaybackTuning.preampGain(0, -99), 0.001f);
        assertEquals(1.414f, PlaybackTuning.pitchFactor(1f, 6), 0.001f);
        assertEquals(1.25f, PlaybackTuning.pitchFactor(1.25f, 0), 0f);
        assertEquals(-1, NativePeakLimiter.threshold(0));
        assertEquals(-12, NativePeakLimiter.threshold(-99));
    }

    private static ByteBuffer pcm(int frames, int right) {
        ByteBuffer buffer = ByteBuffer.allocate(frames * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < frames; i++) buffer.putShort((short) 0).putShort((short) right);
        buffer.flip();
        return buffer;
    }
}
