package net.oddship.movealarm;

enum Exercise {
    PUSH_UP("Push-ups", "reps", 5, "Set the phone low, in front or to one side. Start in a high plank."),
    JACK("Jumping jacks", "reps", 10, "Face the camera. Keep your hands and feet in frame."),
    DANCE("Dance", "sec", 15, "Face the camera. Move your arms and step side to side.");

    final String title;
    final String unit;
    final int defaultGoal;
    final String instructions;

    Exercise(String title, String unit, int defaultGoal, String instructions) {
        this.title = title;
        this.unit = unit;
        this.defaultGoal = defaultGoal;
        this.instructions = instructions;
    }

    int maxGoal() { return this == DANCE ? 120 : 50; }

    static Exercise parse(String name) {
        try { return valueOf(name); }
        catch (IllegalArgumentException | NullPointerException ignored) { return PUSH_UP; }
    }
}
