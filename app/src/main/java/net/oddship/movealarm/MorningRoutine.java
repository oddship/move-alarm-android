package net.oddship.movealarm;

final class MorningRoutine {
    record Move(String title, String cue) {}
    static final Move[] MOVES = {
        new Move("March in place", "Start with feet together. Lift one foot, lower and switch."),
        new Move("Arm raises", "Raise both hands above your shoulders, then lower to your hips."),
        new Move("Side steps", "Step out wide, then bring your feet together. Switch sides."),
        new Move("Side reaches", "Reach one hand overhead, lower and switch arms."),
        new Move("Step jacks", "Step wide and raise both arms. Return to centre."),
        new Move("Knee lifts", "Lift one knee, lower it and switch sides."),
        new Move("Easy walk", "Walk slowly in place. Lift each foot clear of the floor."),
        new Move("Side taps", "Tap one foot out to the side, then bring it back."),
        new Move("Elbow bends", "Lift both hands to your shoulders, then lower to your hips.")
    };
    static final int[] DEFAULT = {0, 1, 2, 3, 4, 5, 6};
    static final long TOTAL = DEFAULT.length * 60_000L;
    // All distances are relative to torso height. Each rep needs a neutral
    // position followed by a distinct extension. Never count a held pose twice.
    static final class Tracker {
        private boolean armed;
        private long last = -1;
        private int stable;

        void reset() { armed = false; last = -1; stable = 0; }

        boolean update(int move, long now, float footLift, float width, float kneeLift,
                       float highHand, float lowHand) {
            boolean ready = switch (move) {
                case 0, 6 -> footLift < .07f;
                case 2, 7 -> width < .72f;
                case 4 -> width < .72f && highHand < .48f;
                case 5 -> kneeLift < .09f;
                default -> highHand < .48f;
            };
            boolean extended = switch (move) {
                case 0, 6 -> footLift > .16f;
                case 1 -> lowHand > 1.1f;
                case 2, 7 -> width > 1.04f;
                case 3 -> highHand > 1.28f;
                case 4 -> width > 1.04f && lowHand > 1f;
                case 5 -> kneeLift > .25f;
                case 8 -> lowHand > .84f;
                default -> false;
            };
            if (ready) armed = true;
            if (!armed || !extended) { stable = 0; return false; }
            if (++stable < 2 || (last >= 0 && now - last < 280)) return false;
            armed = false;
            stable = 0;
            last = now;
            return true;
        }

        boolean active(long now) { return last >= 0 && now - last < 4500; }
    }

    static boolean earnsCredit(long elapsed, boolean timed, boolean skipped, int[] counts) {
        return elapsed >= TOTAL && !timed && !skipped && counts.length == DEFAULT.length
                && java.util.Arrays.stream(counts).allMatch(count -> count > 0);
    }

    record Phase(int index, boolean resting, long remaining, long end) {}
    static Phase at(long elapsed) {
        if (elapsed >= TOTAL) return null;
        int index = (int) (elapsed / 60_000);
        boolean resting = elapsed % 60_000 >= 45_000;
        long end = index * 60_000L + (resting ? 60_000 : 45_000);
        return new Phase(index, resting, (end - elapsed + 999) / 1000, end);
    }
}
