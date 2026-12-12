package net.oddship.movealarm;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;

final class CoachVoice {
    private TextToSpeech speech;
    private String previous = "";
    private int spoken;
    private long changed, last;
    private boolean ready;

    private int generation;

    static boolean enabled(Context context) {
        return context.getSharedPreferences("coach", 0).getBoolean("voice", false);
    }

    static android.widget.Button toggle(Context context, CoachVoice session) {
        android.widget.Button button = Ui.button(context, "", false);
        Runnable refresh = () -> {
            boolean on = enabled(context);
            button.setText(on ? "Voice coach on" : "Voice coach off");
            button.setSelected(on);
            button.setTextColor(on ? MorningViews.GOLD : Ui.MUTED);
            if (session == null) return;
            session.close();
            if (on) session.enable(context, () -> {
                session.close();
                button.setText("Voice on · offline English unavailable");
            });
        };
        button.setOnClickListener(view -> {
            context.getSharedPreferences("coach", 0).edit().putBoolean("voice", !enabled(context)).apply();
            refresh.run();
        });
        refresh.run();
        return button;
    }

    void prompt(String line) {
        if (ready && !line.equals(previous)) {
            previous = line;
            say(line, android.os.SystemClock.elapsedRealtime());
        }
    }

    private void enable(Context context, Runnable unavailable) {
        int token = ++generation;
        try {
            speech = new TextToSpeech(context.getApplicationContext(), status -> {
                if (token != generation || speech == null) return;
                if (status == TextToSpeech.SUCCESS && speech.getVoices() != null) {
                    for (Voice voice : speech.getVoices()) {
                        if (voice.getFeatures() == null || voice.isNetworkConnectionRequired() || !"en".equals(voice.getLocale().getLanguage())
                                || voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
                        if (speech.setVoice(voice) == TextToSpeech.SUCCESS) {
                            ready = true;
                            return;
                        }
                    }
                }
                unavailable.run();
            });
        } catch (RuntimeException unavailableEngine) { unavailable.run(); }
    }

    void feedback(String cue, int count, int goal, long now, boolean dance, boolean game) {
        if (!ready) return;
        if (!cue.equals(previous)) { previous = cue; changed = now; }
        if (count > spoken) {
            spoken = count;
            if (count == goal) say("Nice work. All done.", now);
            else if (game) say(cue, now);
            else if (!dance || count % 5 == 0) say(String.valueOf(count), now);
        } else if (now - changed >= (game ? 300 : 1400) && now - last >= (game ? 4000 : 6000)) {
            say(cue, now);
        }
    }

    private void say(String line, long now) {
        last = now;
        speech.speak(line, TextToSpeech.QUEUE_FLUSH, null, "coach");
    }

    void stop() { previous = ""; if (speech != null) speech.stop(); }
    void close() {
        generation++;
        previous = "";
        ready = false;
        if (speech != null) { speech.stop(); speech.shutdown(); speech = null; }
    }
}
