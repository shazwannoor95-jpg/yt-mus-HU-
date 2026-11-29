// SPDX-License-Identifier: GPL-3.0-only
package my.ytmhu;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Reads a short leading window of authorized local PCM. The reported offset is on the original file clock. */
final class LocalSilenceScan {
    private static final int WINDOW_MS = 1500;

    static int leadingMs(File file, int thresholdDb) {
        MediaExtractor input = new MediaExtractor();
        MediaCodec decoder = null;
        try {
            input.setDataSource(file.getAbsolutePath());
            MediaFormat format = input.getTrackFormat(0);
            int track = "audio/mp4a-latm".equals(format.getString(MediaFormat.KEY_MIME)) ? 0 : 1;
            format = input.getTrackFormat(track);
            input.selectTrack(track);
            decoder = MediaCodec.createDecoderByType("audio/mp4a-latm");
            decoder.configure(format, null, null, 0);
            decoder.start();
            return decode(input, decoder, thresholdDb);
        } catch (Exception unavailable) {
            return 0;
        } finally {
            try {
                if (decoder != null) decoder.release();
            } catch (RuntimeException released) {
                // Some vendor decoders already release resources after an error.
            } finally {
                input.release();
            }
        }
    }

    private static int decode(MediaExtractor input, MediaCodec decoder, int thresholdDb) {
        long deadline = SystemClock.elapsedRealtime() + 1000;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        Window window = null;
        boolean inputDone = false;
        while (!Thread.currentThread().isInterrupted() && SystemClock.elapsedRealtime() < deadline) {
            int in = inputDone ? -1 : decoder.dequeueInputBuffer(0);
            if (in >= 0) {
                long stamp = input.getSampleTime();
                ByteBuffer buffer = decoder.getInputBuffer(in);
                if (buffer == null) return 0;
                buffer.clear();
                int size = stamp >= 0 && stamp < (WINDOW_MS + 100L) * 1000 ? input.readSampleData(buffer, 0) : -1;
                inputDone = size < 0;
                decoder.queueInputBuffer(in, 0, Math.max(0, size), Math.max(0, stamp),
                        inputDone ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                if (!inputDone) input.advance();
            }
            int out = decoder.dequeueOutputBuffer(info, 2000);
            if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                MediaFormat format = decoder.getOutputFormat();
                if (window != null || format.containsKey(MediaFormat.KEY_PCM_ENCODING)
                        && format.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT) return 0;
                int rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                int channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                if (rate < 8000 || rate > 96000 || channels < 1 || channels > 2) return 0;
                window = new Window(rate, channels, thresholdDb);
            } else if (out >= 0) {
                try {
                    if (info.size > 0) {
                        ByteBuffer buffer = decoder.getOutputBuffer(out);
                        if (window == null || buffer == null) return 0;
                        buffer.order(ByteOrder.LITTLE_ENDIAN).position(info.offset).limit(info.offset + info.size);
                        int result = window.inspect(buffer, info.presentationTimeUs);
                        if (result >= 0) return result;
                    }
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return 0;
                } finally {
                    decoder.releaseOutputBuffer(out, false);
                }
            }
        }
        return 0;
    }

    static final class Window {
        private final int rate, channels, threshold;
        private int frames;

        Window(int rate, int channels, int thresholdDb) {
            this.rate = rate;
            this.channels = channels;
            int db = Math.max(-70, Math.min(-45, thresholdDb));
            threshold = Math.max(1, (int) Math.round(32767 * Math.pow(10, db / 20.0)));
        }

        /** Returns -1 while more samples are needed, or the safe original timestamp to seek to. */
        int inspect(ByteBuffer pcm, long timestampUs) {
            if (Math.abs(timestampUs - frames * 1_000_000L / rate) > 32_000 || pcm.remaining() % (channels * 2) != 0) return 0;
            while (pcm.hasRemaining()) {
                int peak = 0;
                for (int i = 0; i < channels; i++) peak = Math.max(peak, Math.abs((int) pcm.getShort()));
                int time = frames++ * 1000 / rate;
                if (time >= WINDOW_MS) return 0;
                if (peak >= threshold) return time >= 250 ? time - 80 : 0;
            }
            return -1;
        }
    }
}
