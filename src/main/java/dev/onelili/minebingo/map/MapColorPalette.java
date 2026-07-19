package dev.onelili.minebingo.map;

/** Converts RGB colors to the byte indexes used by Minecraft map packets. */
final class MapColorPalette {

    private static final int FIRST_OPAQUE_COLOR = 4;
    private static final int[] BRIGHTNESS = {180, 220, 255, 135};

    /** Base colors for protocol map indexes 4 through 247, in groups of four shades. */
    private static final int[] BASE_COLORS = {
            0x7FB238, 0xF7E9A3, 0xC7C7C7, 0xFF0000, 0xA0A0FF, 0xA7A7A7, 0x007C00, 0xFFFFFF,
            0xA4A8B8, 0x976D4D, 0x707070, 0x4040FF, 0x8F7748, 0xFFFCF5, 0xD87F33, 0xB24CD8,
            0x6699D8, 0xE5E533, 0x7FCC19, 0xF27FA5, 0x4C4C4C, 0x999999, 0x4C7F99, 0x7F3FB2,
            0x334CB2, 0x664C33, 0x667F33, 0x993333, 0x191919, 0xFAEE4D, 0x5CDBD5, 0x4A80FF,
            0x00D93A, 0x815631, 0x700200, 0xD1B1A1, 0x9F5224, 0x95576C, 0x706C8A, 0xBA8524,
            0x677535, 0xA04D4E, 0x392923, 0x876B62, 0x575C5C, 0x7A4958, 0x4C3E5C, 0x4C3223,
            0x4C522A, 0x8E3C2E, 0x251610, 0xBD3031, 0x943F61, 0x5C191D, 0x167E86, 0x3A8E8C,
            0x562C3E, 0x14B485, 0x646464, 0xD8AF93, 0x7FA796
    };

    private static final int[] COLORS = createColors();

    private MapColorPalette() {
    }

    static byte matchColor(int rgb) {
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        long bestDistance = Long.MAX_VALUE;
        int bestIndex = 0;

        for (int index = 0; index < COLORS.length; index++) {
            int candidate = COLORS[index];
            int candidateRed = (candidate >> 16) & 0xFF;
            int redMean = red + candidateRed;
            int redDifference = red - candidateRed;
            int greenDifference = green - ((candidate >> 8) & 0xFF);
            int blueDifference = blue - (candidate & 0xFF);
            long distance = (long) (1024 + redMean) * redDifference * redDifference
                    + 2048L * greenDifference * greenDifference
                    + (long) (1534 - redMean) * blueDifference * blueDifference;
            if (distance < bestDistance) {
                bestDistance = distance;
                bestIndex = index;
            }
        }
        return (byte) (bestIndex + FIRST_OPAQUE_COLOR);
    }

    static int color(int protocolIndex) {
        if (protocolIndex < FIRST_OPAQUE_COLOR
                || protocolIndex >= FIRST_OPAQUE_COLOR + COLORS.length) {
            throw new IllegalArgumentException("Unsupported opaque map color index: " + protocolIndex);
        }
        return COLORS[protocolIndex - FIRST_OPAQUE_COLOR];
    }

    static int lastProtocolIndex() {
        return FIRST_OPAQUE_COLOR + COLORS.length - 1;
    }

    private static int[] createColors() {
        int[] colors = new int[BASE_COLORS.length * BRIGHTNESS.length];
        int index = 0;
        for (int base : BASE_COLORS) {
            int red = (base >> 16) & 0xFF;
            int green = (base >> 8) & 0xFF;
            int blue = base & 0xFF;
            for (int brightness : BRIGHTNESS) {
                colors[index++] = (red * brightness / 255) << 16
                        | (green * brightness / 255) << 8
                        | blue * brightness / 255;
            }
        }
        return colors;
    }
}
