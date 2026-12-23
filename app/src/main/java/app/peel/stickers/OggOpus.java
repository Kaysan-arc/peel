package app.peel.stickers;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;

/** Writes mono Opus packets as an Ogg file. Android's own muxer writes wrong timestamps, which WhatsApp rejects. */
final class OggOpus {
    static final int PRE_SKIP = 312;
    static final int PACKET_SAMPLES = 960; // 20 ms at 48 kHz
    private static final int PACKETS_PER_PAGE = 25;
    private static final int[] CRC = new int[256];

    static {
        for (int i = 0; i < 256; i++) {
            int r = i << 24;
            for (int j = 0; j < 8; j++) {
                r = r < 0 ? r << 1 ^ 0x04C11DB7 : r << 1;
            }
            CRC[i] = r;
        }
    }

    private OggOpus() {
    }

    static byte[] write(List<byte[]> packets) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] head = {'O', 'p', 'u', 's', 'H', 'e', 'a', 'd', 1, 1, (byte) PRE_SKIP, PRE_SKIP >> 8, (byte) 0x80, (byte) 0xBB, 0, 0, 0, 0, 0};
        byte[] tags = "OpusTags\u0004\0\0\0Peel\0\0\0\0".getBytes(StandardCharsets.US_ASCII);
        page(out, 2, 0, 0, Collections.singletonList(head));
        page(out, 0, 0, 1, Collections.singletonList(tags));
        int number = 2;
        for (int from = 0; from < packets.size(); from += PACKETS_PER_PAGE) {
            int to = Math.min(packets.size(), from + PACKETS_PER_PAGE);
            page(out, to == packets.size() ? 4 : 0, (long) to * PACKET_SAMPLES, number++, packets.subList(from, to));
        }
        return out.toByteArray();
    }

    private static void page(ByteArrayOutputStream out, int flags, long position, int number, List<byte[]> packets) {
        ByteArrayOutputStream sizes = new ByteArrayOutputStream();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (byte[] packet : packets) {
            for (int left = packet.length; ; left -= 255) {
                sizes.write(Math.min(left, 255));
                if (left < 255) {
                    break;
                }
            }
            body.write(packet, 0, packet.length);
        }
        ByteArrayOutputStream page = new ByteArrayOutputStream();
        page.write("OggS\0".getBytes(StandardCharsets.US_ASCII), 0, 5);
        page.write(flags);
        put(page, position, 8);
        put(page, 0x5045454C, 4);
        put(page, number, 4);
        put(page, 0, 4);
        page.write(sizes.size());
        page.write(sizes.toByteArray(), 0, sizes.size());
        page.write(body.toByteArray(), 0, body.size());
        byte[] data = page.toByteArray();
        int crc = 0;
        for (byte b : data) {
            crc = crc << 8 ^ CRC[crc >>> 24 ^ b & 0xFF];
        }
        for (int i = 0; i < 4; i++) {
            data[22 + i] = (byte) (crc >>> 8 * i);
        }
        out.write(data, 0, data.length);
    }

    private static void put(ByteArrayOutputStream out, long value, int bytes) {
        for (int i = 0; i < bytes; i++) {
            out.write((int) (value >>> 8 * i));
        }
    }
}
