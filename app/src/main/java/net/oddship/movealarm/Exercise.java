package net.oddship.movealarm;

enum Exercise {
    PUSH_UP("Push-ups", "reps", 5, "Set the phone low, directly in front of your head or to one side. Start in a high plank.",
            R.drawable.pose_push_ups, "Side-view push-up example. Straight arms at the top, then bend your elbows to lower."),
    JACK("Jumping jacks", "reps", 10, "Face the camera. Keep your hands and feet in frame.",
            R.drawable.pose_jumping_jacks, "Jumping-jack example. Arms down and feet together, then hands up and feet apart."),
    DANCE("Dance", "sec", 15, "Face the camera. Move your arms and step side to side.",
            R.drawable.pose_dance, "Dance example. Step and reach, then shift your weight and lift your arms.");

    final String title;
    final String unit;
    final int defaultGoal;
    final String instructions;

    final int exampleImage;
    final String exampleDescription;

    Exercise(String title, String unit, int defaultGoal, String instructions, int exampleImage, String exampleDescription) {
        this.title = title;
        this.unit = unit;
        this.defaultGoal = defaultGoal;
        this.instructions = instructions;
        this.exampleImage = exampleImage;
        this.exampleDescription = exampleDescription;
    }

    int maxGoal() { return this == DANCE ? 120 : 50; }

    static Exercise parse(String name) {
        try { return valueOf(name); }
        catch (IllegalArgumentException | NullPointerException ignored) { return PUSH_UP; }
    }
}
