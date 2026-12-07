package com.seacat.grumhome;

import android.os.Build;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.util.ArrayList;
import java.util.Locale;

/**
 * 🔈 구름 홈의 작은 목소리 다리 — 짧은 안내를 읽어 주고(speak), 한 번 듣습니다(listenOnce).
 * 긴 대화·AI 목소리는 구름 앱이 맡아요. 여기서는 폰의 기본 음성(TTS)만 써요.
 *
 * JS(window.Capacitor.registerPlugin('GrumNative')):
 *   speak({ text, rate, pitch })   읽어 주기
 *   stop()                         읽던 소리 멈추기
 *   listenOnce({ lang })           한 번 듣고 -> { text }
 */
@CapacitorPlugin(name = "GrumNative")
public class GrumVoicePlugin extends Plugin {
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private SpeechRecognizer sr;
    private PluginCall pendingListen;

    private void ensureTts() {
        if (tts != null) return;
        try {
            tts = new TextToSpeech(getContext(), status -> {
                ttsReady = status == TextToSpeech.SUCCESS;
                if (ttsReady) {
                    try {
                        tts.setLanguage(Locale.KOREAN);
                        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                            @Override public void onStart(String id) { }
                            @Override public void onDone(String id) { }
                            @Override public void onError(String id) { }
                        });
                    } catch (Exception ignored) { }
                }
            });
        } catch (Exception ignored) { }
    }

    @PluginMethod
    public void speak(PluginCall call) {
        String text = call.getString("text", "");
        if (text == null || text.trim().isEmpty()) { call.resolve(); return; }
        float rate = call.getFloat("rate", 1.0f) == null ? 1.0f : call.getFloat("rate", 1.0f);
        float pitch = call.getFloat("pitch", 1.0f) == null ? 1.0f : call.getFloat("pitch", 1.0f);
        ensureTts();
        long tries = 0;
        while (!ttsReady && tts != null && tries++ < 40) { try { Thread.sleep(25); } catch (InterruptedException e) { break; } }   // TTS 준비는 몇백 ms
        try {
            if (tts != null && ttsReady) {
                tts.setSpeechRate(Math.max(0.4f, Math.min(2f, rate)));
                tts.setPitch(Math.max(0.5f, Math.min(2f, pitch)));
                String id = "grum" + System.currentTimeMillis();
                if (Build.VERSION.SDK_INT >= 21) tts.speak(String.valueOf(text).substring(0, Math.min(600, text.length())), TextToSpeech.QUEUE_FLUSH, null, id);
                else tts.speak(String.valueOf(text), TextToSpeech.QUEUE_FLUSH, null);
            }
        } catch (Exception ignored) { }
        call.resolve();
    }

    @PluginMethod
    public void stop(PluginCall call) {
        try { if (tts != null) tts.stop(); } catch (Exception ignored) { }
        call.resolve();
    }

    @PluginMethod
    public void listenOnce(PluginCall call) {
        if (pendingListen != null) { try { pendingListen.resolve(new JSObject().put("text", "")); } catch (Exception ignored) { } pendingListen = null; }
        if (androidx.core.content.ContextCompat.checkSelfPermission(getContext(), android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            try { androidx.core.app.ActivityCompat.requestPermissions(getActivity(), new String[]{android.Manifest.permission.RECORD_AUDIO}, 9101); } catch (Exception ignored) { }
            call.reject("mic_permission"); return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(getContext())) { call.reject("no_speech"); return; }
        pendingListen = call;
        getActivity().runOnUiThread(() -> {
            try {
                if (sr != null) { try { sr.cancel(); sr.destroy(); } catch (Exception ignored) { } }
                sr = SpeechRecognizer.createSpeechRecognizer(getContext());
                sr.setRecognitionListener(new RecognitionListener() {
                    @Override public void onReadyForSpeech(android.os.Bundle b) { }
                    @Override public void onBeginningOfSpeech() { }
                    @Override public void onRmsChanged(float v) { }
                    @Override public void onBufferReceived(byte[] b) { }
                    @Override public void onEndOfSpeech() { }
                    @Override public void onEvent(int t, android.os.Bundle b) { }
                    @Override public void onPartialResults(android.os.Bundle b) { }
                    @Override public void onResults(android.os.Bundle b) {
                        String t = first(b);
                        finishListen(t == null ? "" : t);
                    }
                    @Override public void onError(int e) { finishListen(""); }
                });
                android.content.Intent i = new android.content.Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, call.getString("lang", "ko-KR"));
                i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
                i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L);
                sr.startListening(i);
            } catch (Exception e) { finishListen(""); }
        });
    }

    private String first(android.os.Bundle b) {
        ArrayList<String> l = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return l == null || l.isEmpty() ? null : l.get(0);
    }

    private void finishListen(String text) {
        try { if (sr != null) { sr.cancel(); sr.destroy(); } } catch (Exception ignored) { }
        sr = null;
        PluginCall c = pendingListen; pendingListen = null;
        if (c != null) { try { c.resolve(new JSObject().put("text", text == null ? "" : text)); } catch (Exception ignored) { } }
    }

    @Override protected void handleOnDestroy() {
        try { if (tts != null) { tts.stop(); tts.shutdown(); } } catch (Exception ignored) { }
        tts = null;
        try { if (sr != null) { sr.cancel(); sr.destroy(); } } catch (Exception ignored) { }
        super.handleOnDestroy();
    }
}
