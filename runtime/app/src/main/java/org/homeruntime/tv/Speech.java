package org.homeruntime.tv;

import android.content.Context;
import android.speech.tts.TextToSpeech;

/** Reads a «TTS» notification aloud with the phone's voice, then releases the engine. */
final class Speech {
    private Speech() {}

    static void say(Context context, String text) {
        var app = context.getApplicationContext();
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            var holder = new TextToSpeech[1];
            holder[0] = new TextToSpeech(app, status -> {
                var engine = holder[0];
                if (status != TextToSpeech.SUCCESS || engine == null) {
                    if (engine != null) engine.shutdown();
                    return;
                }
                engine.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                    @Override public void onStart(String id) {}
                    @Override public void onDone(String id) { engine.shutdown(); }
                    @Override public void onError(String id) { engine.shutdown(); }
                });
                engine.speak(text, TextToSpeech.QUEUE_ADD, null, "hogar-tts");
            });
        });
    }
}
