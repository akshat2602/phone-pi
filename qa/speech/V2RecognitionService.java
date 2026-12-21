package dev.piremote.qa.speech;

import android.content.Intent;
import android.content.ContextParams;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.speech.RecognitionService;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import java.util.ArrayList;
import java.util.Collections;

public final class V2RecognitionService extends RecognitionService {
    private static final String PARTIAL = "In dark mode, make the chart labels brighter";
    private static final String FINAL = PARTIAL + " and soften the grid lines.";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Callback active;
    private boolean partialPending;
    private boolean finishing;

    @Override
    protected void onStartListening(Intent intent, Callback callback) {
        active = callback;
        if (!"ranchu".equals(Build.HARDWARE) && !"goldfish".equals(Build.HARDWARE)) {
            deliver(callback, () -> callback.error(SpeechRecognizer.ERROR_CLIENT));
            onCancel(callback);
            return;
        }
        // Attribute this session to the foreground client. No audio source is opened.
        createContext(new ContextParams.Builder()
                .setNextAttributionSource(callback.getCallingAttributionSource()).build());
        partialPending = intent.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
        deliver(callback, () -> {
            callback.readyForSpeech(new Bundle());
            callback.beginningOfSpeech();
        });
        if (active != callback) return;
        handler.postDelayed(() -> deliver(callback, () -> {
            callback.rmsChanged(7f);
            emitPartial(callback);
        }), 650);
        handler.postDelayed(() -> onStopListening(callback), 7000);
    }

    @Override
    protected void onStopListening(Callback callback) {
        if (active != callback || finishing) return;
        finishing = true;
        handler.removeCallbacksAndMessages(null);
        deliver(callback, () -> {
            emitPartial(callback);
            callback.endOfSpeech();
        });
        if (active != callback) return;
        handler.postDelayed(() -> {
            deliver(callback, () -> callback.results(transcript(FINAL)));
            onCancel(callback);
        }, 750);
    }

    @Override
    protected void onCancel(Callback callback) {
        if (active != callback) return;
        handler.removeCallbacksAndMessages(null);
        active = null;
        finishing = false;
    }

    @Override
    public void onDestroy() {
        onCancel(active);
        super.onDestroy();
    }

    private void emitPartial(Callback callback) throws RemoteException {
        if (!partialPending) return;
        partialPending = false;
        callback.partialResults(transcript(PARTIAL));
    }

    private void deliver(Callback callback, Delivery delivery) {
        if (active != callback) return;
        try {
            delivery.send();
        } catch (RemoteException disconnected) {
            onCancel(callback);
        }
    }

    private static Bundle transcript(String text) {
        Bundle result = new Bundle();
        result.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION,
                new ArrayList<>(Collections.singletonList(text)));
        return result;
    }

    private interface Delivery {
        void send() throws RemoteException;
    }
}
