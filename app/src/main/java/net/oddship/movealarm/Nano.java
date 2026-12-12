package net.oddship.movealarm;

import android.os.Handler;
import android.os.Looper;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.genai.common.FeatureStatus;
import com.google.mlkit.genai.prompt.Generation;
import com.google.mlkit.genai.prompt.GenerativeModel;
import com.google.mlkit.genai.prompt.java.GenerativeModelFutures;

import java.util.function.Consumer;

// Screen-scoped. Never starts model downloads or opens a network fallback.
final class Nano {
    private final Handler main = new Handler(Looper.getMainLooper());
    private GenerativeModel model;
    private GenerativeModelFutures client;
    private ListenableFuture<?> pending;

    void probe(Runnable available) {
        close();
        try {
            model = Generation.INSTANCE.getClient();
            client = GenerativeModelFutures.from(model);
            request(client.checkStatus(), status -> {
                if (status != null && status == FeatureStatus.AVAILABLE) available.run();
                else close();
            });
        } catch (RuntimeException | LinkageError unsupported) { close(); }
    }

    void ask(String prompt, Consumer<String> done) {
        try {
            if (client == null) { done.accept(null); return; }
            request(client.generateContent(prompt), response -> {
                if (response == null || response.getCandidates().isEmpty()) done.accept(null);
                else {
                    String text = response.getCandidates().get(0).getText();
                    done.accept(text == null ? null : text.trim());
                }
            });
        } catch (RuntimeException | LinkageError unavailable) { done.accept(null); }
    }

    private <T> void request(ListenableFuture<T> task, Consumer<T> done) {
        cancel();
        pending = task;
        main.postDelayed(() -> {
            if (pending != task) return;
            cancel();
            done.accept(null);
        }, 20000);
        task.addListener(() -> {
            if (pending != task) return;
            main.removeCallbacksAndMessages(null);
            pending = null;
            T result = null;
            try { result = task.get(); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            catch (java.util.concurrent.ExecutionException | java.util.concurrent.CancellationException ignored) {}
            done.accept(result);
        }, main::post);
    }

    void cancel() {
        main.removeCallbacksAndMessages(null);
        if (pending != null) pending.cancel(true);
        pending = null;
    }

    void close() {
        cancel();
        if (model != null) model.close();
        model = null;
        client = null;
    }
}
