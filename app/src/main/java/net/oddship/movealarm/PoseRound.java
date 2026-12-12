package net.oddship.movealarm;

import java.util.Random;

/** A round advances only after a stable match. Coordinates are normalised by shoulder width. */
final class PoseRound {
    static final String[] NAMES = {"Hands up", "Wings out", "Hands down", "Left hand up", "Right hand up"};
    static final int HOLD = 600;
    private final String sequence;
    private long since = -1, last = -1;
    int count;
    int percent;

    PoseRound(String sequence, int progress) {
        this.sequence = sequence;
        count = progress;
    }

    static boolean valid(String s) {
        if (s == null || !s.matches("[0-4]{6}")) return false;
        for (int i = 1; i < s.length(); i++) if (s.charAt(i) == s.charAt(i-1)) return false;
        return true;
    }

    static String shuffle() {
        Random random = new Random();
        StringBuilder ids = new StringBuilder();
        while (ids.length() < 6) {
            char id = (char) ('0' + random.nextInt(5));
            if (ids.length() == 0 || ids.charAt(ids.length()-1) != id) ids.append(id);
        }
        return ids.toString();
    }

    int target() { return sequence.charAt(Math.min(count, 5)) - '0'; }
    void reset() { since = last = -1; percent = 0; }

    static int detect(float lx, float ly, float rx, float ry,
                      float lw, float lh, float rw, float rh) {
        float width = Math.abs(lx - rx);
        if (width < 12) return -1;
        float left = (ly - lh) / width, right = (ry - rh) / width;
        boolean leftUp = left > .48f, rightUp = right > .48f;
        boolean leftDown = left < -.48f, rightDown = right < -.48f;
        if (leftUp && rightUp) return 0;
        if (Math.abs(left) < .36f && Math.abs(right) < .36f
                && (lw-lx)*(lx-rx) > .55f*width*width && (rw-rx)*(rx-lx) > .55f*width*width) return 1;
        if (leftDown && rightDown) return 2;
        if (leftUp && rightDown) return 3;
        if (rightUp && leftDown) return 4;
        return -1;
    }

    String accept(int pose, long now) {
        if (last < 0 || now - last > 400 || now < last) reset();
        last = now;
        if (pose != target()) {
            since = -1;
            percent = 0;
        } else {
            if (since < 0) since = now;
            percent = (int) ((now - since) * 100 / HOLD);
            if (percent >= 100) {
                count++;
                reset();
                if (count == 6) return "Round complete";
            }
        }
        return NAMES[target()];
    }
}
