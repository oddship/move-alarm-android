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

    void enable(Context context, Runnable unavailable) {
        try {
            speech = new TextToSpeech(context.getApplicationContext(), status -> {
                if (speech == null) return;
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

    void stop() { if (speech != null) speech.stop(); }
    void close() {
        ready = false;
        if (speech != null) { speech.stop(); speech.shutdown(); speech = null; }
    }
}
