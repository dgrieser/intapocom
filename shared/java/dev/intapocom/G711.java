package dev.intapocom;

final class G711 {
    private G711() {}

    static byte encodeA(short pcm) {
        int value = pcm >= 0 ? pcm : ~pcm;
        int exponent = Math.max(0, 24 - Integer.numberOfLeadingZeros(value));
        int mantissa = (value >> Math.max(4, exponent + 3)) & 15;
        return (byte) ((exponent << 4 | mantissa) ^ (pcm >= 0 ? 0xd5 : 0x55));
    }

    static short decodeA(byte code) {
        int value = (code & 255) ^ 0x55;
        int exponent = (value >> 4) & 7;
        int magnitude = ((value & 15) << 4) + 8;
        if (exponent != 0) magnitude = (magnitude + 256) << (exponent - 1);
        return (short) ((value & 128) == 0 ? -magnitude : magnitude);
    }

    static short decodeMu(byte code) {
        int value = ~code;
        int magnitude = (((value & 15) * 8 + 132) << ((value >> 4) & 7)) - 132;
        return (short) ((value & 128) == 0 ? magnitude : -magnitude);
    }
}
