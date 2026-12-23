package app.peel.stickers;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Build;

import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;

/** Takes a video's sound and turns it into the small mono Opus file WhatsApp wants. */
final class StickerSound {
    private static final int RATE = 48000;
    private static final int MAX_MS = 9500;
    private static final int LIMIT = 250 * 1024;

    private StickerSound() {
    }

    static boolean mayHaveSound(byte[] data) {
        boolean mp4 = data.length > 12 && data[4] == 'f' && data[5] == 't' && data[6] == 'y' && data[7] == 'p';
        boolean webm = data.length > 12 && (data[0] & 0xFF) == 0x1A && (data[1] & 0xFF) == 0x45;
        return mp4 || webm;
    }

    /** Returns null when there is no sound, or only silence. */
    @Nullable
    static byte[] fromVideo(byte[] video, File tempDir, int startMs, int lengthMs) throws IOException {
        if (Build.VERSION.SDK_INT < 29) {
            return null; // older phones can't write Opus
        }
        File in = File.createTempFile("sound", null, tempDir);
        try {
            try (FileOutputStream stream = new FileOutputStream(in)) {
                stream.write(video);
            }
            short[] samples = decode(in.getPath(), startMs, Math.min(MAX_MS, lengthMs));
            if (samples == null || !normalize(samples)) {
                return null;
            }
            byte[] sound = encode(samples);
            return sound.length <= LIMIT ? sound : null;
        } catch (IllegalStateException | IllegalArgumentException e) {
            throw new IOException("sound could not be read", e);
        } finally {
            in.delete();
        }
    }

    /** Decodes the first audio track to 48 kHz mono. */
    @Nullable
    private static short[] decode(String path, int startMs, int lengthMs) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(path);
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount() && format == null; i++) {
                String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    format = extractor.getTrackFormat(i);
                    extractor.selectTrack(i);
                }
            }
            if (format == null) {
                return null;
            }
            if (startMs > 0) {
                extractor.seekTo(startMs * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            }
            int rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, null, null, 0);
            codec.start();
            short[] mono = new short[(int) ((long) rate * lengthMs / 1000)];
            int count = 0;
            boolean fed = false;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long lastProgress = System.nanoTime();
            while (count < mono.length) {
                int slot = fed ? -1 : codec.dequeueInputBuffer(0);
                if (slot >= 0) {
                    int read = extractor.readSampleData(codec.getInputBuffer(slot), 0);
                    fed = read < 0;
                    codec.queueInputBuffer(slot, 0, Math.max(0, read), fed ? 0 : extractor.getSampleTime(), fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    extractor.advance();
                }
                int ready = codec.dequeueOutputBuffer(info, 5000);
                if (ready == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat actual = codec.getOutputFormat();
                    if (actual.containsKey(MediaFormat.KEY_PCM_ENCODING) && actual.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT) {
                        throw new IOException("sound format not supported");
                    }
                    channels = actual.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    int actualRate = actual.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    if (actualRate != rate) {
                        rate = actualRate;
                        mono = new short[(int) ((long) rate * lengthMs / 1000)];
                        count = 0;
                    }
                } else if (ready >= 0) {
                    lastProgress = System.nanoTime();
                    ByteBuffer buffer = codec.getOutputBuffer(ready);
                    buffer.position(info.offset).limit(info.offset + info.size);
                    ShortBuffer pcm = buffer.order(ByteOrder.nativeOrder()).asShortBuffer();
                    long early = startMs > 0 ? (startMs * 1000L - info.presentationTimeUs) * rate / 1000000 : 0;
                    if (early > 0) {
                        pcm.position((int) Math.min(pcm.remaining(), early * channels));
                    }
                    while (pcm.remaining() >= channels && count < mono.length) {
                        int sum = 0;
                        for (int c = 0; c < channels; c++) {
                            sum += pcm.get();
                        }
                        mono[count++] = (short) (sum / channels);
                    }
                    codec.releaseOutputBuffer(ready, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break;
                    }
                } else if (System.nanoTime() - lastProgress > 10_000_000_000L) {
                    throw new IOException("sound took too long to read");
                }
            }
            if (count == 0) {
                return null;
            }
            short[] out = new short[(int) ((long) count * RATE / rate)];
            for (int i = 0; i < out.length; i++) {
                double at = (double) i * rate / RATE;
                int left = Math.min((int) at, count - 1);
                int right = Math.min(left + 1, count - 1);
                out[i] = (short) (mono[left] + (mono[right] - mono[left]) * (at - left));
            }
            return out;
        } finally {
            if (codec != null) {
                codec.release();
            }
            extractor.release();
        }
    }

    /** Evens out the volume. Returns false for silence. */
    private static boolean normalize(short[] samples) {
        int peak = 0;
        for (short sample : samples) {
            peak = Math.max(peak, Math.abs((int) sample));
        }
        if (peak < 200 || samples.length < RATE / 20) {
            return false;
        }
        float gain = Math.min(4f, 26000f / peak);
        for (int i = 0; i < samples.length; i++) {
            samples[i] = (short) (samples[i] * gain);
        }
        return true;
    }

    private static byte[] encode(short[] sound) throws IOException {
        // Players drop the first PRE_SKIP samples' worth, and packets are whole, so round up with silence.
        int packetsNeeded = (sound.length + OggOpus.PRE_SKIP + OggOpus.PACKET_SAMPLES - 1) / OggOpus.PACKET_SAMPLES;
        short[] samples = java.util.Arrays.copyOf(sound, packetsNeeded * OggOpus.PACKET_SAMPLES);
        List<byte[]> packets = new ArrayList<>();
        MediaFormat format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, RATE, 1);
        format.setInteger(MediaFormat.KEY_BIT_RATE, 48000);
        MediaCodec codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS);
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            codec.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int sent = 0;
            boolean fed = false;
            long lastProgress = System.nanoTime();
            while (true) {
                int slot = fed ? -1 : codec.dequeueInputBuffer(0);
                if (slot >= 0) {
                    ByteBuffer buffer = codec.getInputBuffer(slot);
                    buffer.clear();
                    int n = Math.min(buffer.remaining() / 2, samples.length - sent);
                    buffer.order(ByteOrder.nativeOrder()).asShortBuffer().put(samples, sent, n);
                    fed = sent + n == samples.length;
                    codec.queueInputBuffer(slot, 0, n * 2, 1000000L * sent / RATE, fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    sent += n;
                }
                int ready = codec.dequeueOutputBuffer(info, 5000);
                if (ready >= 0) {
                    lastProgress = System.nanoTime();
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        byte[] packet = new byte[info.size];
                        ByteBuffer buffer = codec.getOutputBuffer(ready);
                        buffer.position(info.offset);
                        buffer.get(packet);
                        packets.add(packet);
                    }
                    codec.releaseOutputBuffer(ready, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break;
                    }
                } else if (System.nanoTime() - lastProgress > 10_000_000_000L) {
                    throw new IOException("sound took too long to write");
                }
            }
            return OggOpus.write(packets);
        } finally {
            codec.release();
        }
    }
}
