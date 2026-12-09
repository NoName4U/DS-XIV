package com.limelight.dsxiv;

/**
 * The stream's latest numbers (round trip, frames per second, frames lost), refreshed about every second by the
 * video decoder whether or not Moonlight's statistics overlay is on. The companion bar shows them.
 */
public final class StreamStats {
    private StreamStats() {
    }

    private static volatile int rttMs = -1;
    private static volatile float fps;
    private static volatile float lossPercent;
    private static volatile long updatedAt;

    public static void set(int rtt, float framesPerSecond, float loss) {
        rttMs = rtt;
        fps = framesPerSecond;
        lossPercent = loss;
        updatedAt = android.os.SystemClock.uptimeMillis();
    }

    public static void clear() {
        rttMs = -1;
        updatedAt = 0;
    }

    /** true when the numbers are from the last few seconds */
    public static boolean fresh() {
        return updatedAt != 0 && android.os.SystemClock.uptimeMillis() - updatedAt < 4000;
    }

    public static int rttMs() {
        return rttMs;
    }

    public static float fps() {
        return fps;
    }

    public static float lossPercent() {
        return lossPercent;
    }
}
