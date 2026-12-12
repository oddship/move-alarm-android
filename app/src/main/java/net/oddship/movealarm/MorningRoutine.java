package net.oddship.movealarm;

final class MorningRoutine {
    record Move(String title, String cue) {}
    static final Move[] MOVES = {
        new Move("March in place", "Start slowly. Let your arms swing as you step."),
        new Move("Shoulder rolls", "Roll your shoulders back in small circles. Keep your arms relaxed."),
        new Move("Side steps", "Step right, tap your feet together, then step left."),
        new Move("Heel raises", "Hold a steady support. Lift both heels, then lower slowly."),
        new Move("Step jacks", "Step one foot out as you lift your arms. Return and switch sides."),
        new Move("Knee lifts", "Lift one knee at a time at a comfortable pace."),
        new Move("Easy walk", "Slow your steps, relax your shoulders and breathe normally."),
        new Move("Heel taps", "Tap one heel forward, return, then switch feet."),
        new Move("Arm circles", "Make small circles with relaxed arms.")
    };
    static final int[] DEFAULT = {0, 1, 2, 3, 4, 5, 6};
    static final long TOTAL = DEFAULT.length * 60_000L;
    record Phase(int index, boolean resting, long remaining, long end) {}
    static Phase at(long elapsed) {
        if (elapsed >= TOTAL) return null;
        int index = (int) (elapsed / 60_000);
        boolean resting = elapsed % 60_000 >= 45_000;
        long end = index * 60_000L + (resting ? 60_000 : 45_000);
        return new Phase(index, resting, (end - elapsed + 999) / 1000, end);
    }
}
