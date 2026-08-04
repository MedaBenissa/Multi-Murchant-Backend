package com.platform.name.Buisness.ProductService;

import java.nio.charset.StandardCharsets;
import java.util.Set;

public final class ProductImageDimensionsReader {

    private static final Set<Integer> JPEG_START_OF_FRAME_MARKERS = Set.of(
            0xC0, 0xC1, 0xC2, 0xC3,
            0xC5, 0xC6, 0xC7,
            0xC9, 0xCA, 0xCB,
            0xCD, 0xCE, 0xCF
    );

    private ProductImageDimensionsReader() {
    }

    public static Dimensions read(byte[] bytes, String contentType) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("The uploaded image is empty");
        }

        return switch (contentType) {
            case "image/jpeg" -> readJpeg(bytes);
            case "image/png" -> readPng(bytes);
            case "image/webp" -> readWebp(bytes);
            case "image/avif" -> readAvif(bytes);
            default -> throw new IllegalArgumentException("Unsupported image content type");
        };
    }

    private static Dimensions readPng(byte[] bytes) {
        byte[] signature = new byte[] {
                (byte) 0x89, 0x50, 0x4E, 0x47,
                0x0D, 0x0A, 0x1A, 0x0A
        };

        if (bytes.length < 24) {
            throw invalidImage("PNG");
        }

        for (int index = 0; index < signature.length; index++) {
            if (bytes[index] != signature[index]) {
                throw invalidImage("PNG");
            }
        }

        return dimensions(
                readIntBigEndian(bytes, 16),
                readIntBigEndian(bytes, 20)
        );
    }

    private static Dimensions readJpeg(byte[] bytes) {
        if (bytes.length < 4 || unsigned(bytes[0]) != 0xFF || unsigned(bytes[1]) != 0xD8) {
            throw invalidImage("JPG");
        }

        int offset = 2;

        while (offset + 3 < bytes.length) {
            while (offset < bytes.length && unsigned(bytes[offset]) != 0xFF) {
                offset++;
            }

            while (offset < bytes.length && unsigned(bytes[offset]) == 0xFF) {
                offset++;
            }

            if (offset >= bytes.length) {
                break;
            }

            int marker = unsigned(bytes[offset++]);

            if (marker == 0xD8 || marker == 0xD9 || marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                continue;
            }

            if (offset + 1 >= bytes.length) {
                break;
            }

            int segmentLength = readUnsignedShortBigEndian(bytes, offset);

            if (segmentLength < 2 || offset + segmentLength > bytes.length) {
                break;
            }

            if (JPEG_START_OF_FRAME_MARKERS.contains(marker)) {
                if (segmentLength < 7) {
                    break;
                }

                int height = readUnsignedShortBigEndian(bytes, offset + 3);
                int width = readUnsignedShortBigEndian(bytes, offset + 5);
                return dimensions(width, height);
            }

            offset += segmentLength;
        }

        throw new IllegalArgumentException("The uploaded JPG dimensions could not be read");
    }

    private static Dimensions readAvif(byte[] bytes) {
        /*
         * AVIF stores display dimensions in an Image Spatial
         * Extents (ispe) box. The box can be nested, so scan
         * for the signature and validate its declared size.
         */
        for (int typeOffset = 4; typeOffset + 16 <= bytes.length; typeOffset++) {
            if (!asciiEquals(bytes, typeOffset, "ispe")) {
                continue;
            }

            int boxStart = typeOffset - 4;
            int boxSize = readIntBigEndian(bytes, boxStart);

            if (boxSize < 20 || boxStart + boxSize > bytes.length) {
                continue;
            }

            int width = readIntBigEndian(bytes, typeOffset + 8);
            int height = readIntBigEndian(bytes, typeOffset + 12);
            return dimensions(width, height);
        }

        throw new IllegalArgumentException("The uploaded AVIF dimensions could not be read");
    }

    private static Dimensions readWebp(byte[] bytes) {
        if (bytes.length < 30 || !asciiEquals(bytes, 0, "RIFF") || !asciiEquals(bytes, 8, "WEBP")) {
            throw invalidImage("WebP");
        }

        String format = new String(bytes, 12, 4, StandardCharsets.US_ASCII);

        if ("VP8X".equals(format)) {
            int width = 1 + readUnsignedInt24LittleEndian(bytes, 24);
            int height = 1 + readUnsignedInt24LittleEndian(bytes, 27);
            return dimensions(width, height);
        }

        if ("VP8L".equals(format)) {
            if (unsigned(bytes[20]) != 0x2F) {
                throw invalidImage("WebP");
            }

            int b1 = unsigned(bytes[21]);
            int b2 = unsigned(bytes[22]);
            int b3 = unsigned(bytes[23]);
            int b4 = unsigned(bytes[24]);

            int width = 1 + (((b2 & 0x3F) << 8) | b1);
            int height = 1 + (((b4 & 0x0F) << 10) | (b3 << 2) | ((b2 & 0xC0) >> 6));
            return dimensions(width, height);
        }

        if ("VP8 ".equals(format)
                && unsigned(bytes[23]) == 0x9D
                && unsigned(bytes[24]) == 0x01
                && unsigned(bytes[25]) == 0x2A) {
            int width = readUnsignedShortLittleEndian(bytes, 26) & 0x3FFF;
            int height = readUnsignedShortLittleEndian(bytes, 28) & 0x3FFF;
            return dimensions(width, height);
        }

        throw new IllegalArgumentException("The uploaded WebP dimensions could not be read");
    }

    private static Dimensions dimensions(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("The uploaded image dimensions are invalid");
        }

        return new Dimensions(width, height);
    }

    private static boolean asciiEquals(byte[] bytes, int offset, String expected) {
        if (offset + expected.length() > bytes.length) {
            return false;
        }

        for (int index = 0; index < expected.length(); index++) {
            if (unsigned(bytes[offset + index]) != expected.charAt(index)) {
                return false;
            }
        }

        return true;
    }

    private static int readIntBigEndian(byte[] bytes, int offset) {
        return (unsigned(bytes[offset]) << 24)
                | (unsigned(bytes[offset + 1]) << 16)
                | (unsigned(bytes[offset + 2]) << 8)
                | unsigned(bytes[offset + 3]);
    }

    private static int readUnsignedShortBigEndian(byte[] bytes, int offset) {
        return (unsigned(bytes[offset]) << 8) | unsigned(bytes[offset + 1]);
    }

    private static int readUnsignedShortLittleEndian(byte[] bytes, int offset) {
        return unsigned(bytes[offset]) | (unsigned(bytes[offset + 1]) << 8);
    }

    private static int readUnsignedInt24LittleEndian(byte[] bytes, int offset) {
        return unsigned(bytes[offset])
                | (unsigned(bytes[offset + 1]) << 8)
                | (unsigned(bytes[offset + 2]) << 16);
    }

    private static int unsigned(byte value) {
        return Byte.toUnsignedInt(value);
    }

    private static IllegalArgumentException invalidImage(String type) {
        return new IllegalArgumentException("The uploaded " + type + " file is invalid");
    }

    public record Dimensions(int width, int height) {
    }
}
