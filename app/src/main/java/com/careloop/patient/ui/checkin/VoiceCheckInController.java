package com.careloop.patient.ui.checkin;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognitionSupport;
import android.speech.RecognitionSupportCallback;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import androidx.annotation.NonNull;

import com.careloop.patient.R;
import com.careloop.patient.core.CheckInQuestions;
import com.careloop.patient.core.CheckInTriage;
import com.careloop.patient.core.VoiceAnswerParser;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads each check-in question aloud and listens for the answer with the ON-DEVICE recognizer only.
 * Audio never leaves the phone and is never stored. It never sends the check-in: the patient taps Send.
 * All methods run on the main thread.
 */
public final class VoiceCheckInController {

    public interface Listener {
        void onQuestionStarted(String questionId);
        void onListening(String questionId);
        void onHeard(String questionId, String transcript, int value);
        void onNeedTap(String questionId);
        void onEmergency();
        void onFinished();
        void onUnavailable(int messageRes);
    }

    private static final String UTT_RETRY = "retry";
    private static final String UTT_EMERGENCY = "emergency";
    private static final String UTT_DONE = "done";

    private final Context ctx;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Locale locale = Locale.getDefault();
    private TextToSpeech tts;
    private SpeechRecognizer sr;
    private Intent recognizerIntent;
    private List<String> questions = new ArrayList<>();
    private int index;
    private int retries;
    private boolean stopped;

    public VoiceCheckInController(Context ctx, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.listener = listener;
    }

    /** Question label resource for a question id. */
    public static int labelRes(String id) {
        if (CheckInQuestions.TIRED.equals(id)) return R.string.ci_q_tired;
        if (CheckInQuestions.BREATH.equals(id)) return R.string.ci_q_breath;
        if (CheckInQuestions.SWELLING.equals(id)) return R.string.ci_q_swelling;
        if (CheckInQuestions.DIZZINESS.equals(id)) return R.string.ci_q_dizziness;
        if (CheckInQuestions.FEVER.equals(id)) return R.string.ci_q_fever;
        if (CheckInQuestions.INCISION.equals(id)) return R.string.ci_q_incision;
        if (CheckInQuestions.APPETITE.equals(id)) return R.string.ci_q_appetite;
        return R.string.ci_q_pain;
    }

    /** Chip labels for values 0..max of a choice question (empty for pain). */
    public static int[] chipRes(String id) {
        if (CheckInQuestions.TIRED.equals(id)) return new int[] {R.string.ci_tired_same, R.string.ci_tired_more, R.string.ci_tired_much};
        if (CheckInQuestions.BREATH.equals(id)) return new int[] {R.string.ci_breath_no, R.string.ci_breath_walking, R.string.ci_breath_rest};
        if (CheckInQuestions.SWELLING.equals(id) || CheckInQuestions.FEVER.equals(id)) return new int[] {R.string.ci_no, R.string.ci_yes};
        if (CheckInQuestions.DIZZINESS.equals(id)) return new int[] {R.string.ci_dizzy_no, R.string.ci_dizzy_standing, R.string.ci_dizzy_always};
        if (CheckInQuestions.INCISION.equals(id)) return new int[] {R.string.ci_incision_ok, R.string.ci_incision_red};
        if (CheckInQuestions.APPETITE.equals(id)) return new int[] {R.string.ci_appetite_normal, R.string.ci_appetite_less, R.string.ci_appetite_much_less};
        return new int[0];
    }

    /** Question label, a space, then the chip labels joined with ", " and the last two with " or ". */
    String spokenPrompt(String id) {
        if (CheckInQuestions.PAIN.equals(id)) return ctx.getString(R.string.voice_pain_prompt);
        int[] chips = chipRes(id);
        StringBuilder sb = new StringBuilder(ctx.getString(labelRes(id))).append(' ');
        for (int i = 0; i < chips.length; i++) {
            if (i > 0) sb.append(i == chips.length - 1 ? " " + ctx.getString(R.string.voice_or) + " " : ", ");
            sb.append(ctx.getString(chips[i]));
        }
        return sb.toString();
    }

    public void start(List<String> questionIds) {
        questions = new ArrayList<>(questionIds);
        index = 0;
        stopped = false;
        tts = new TextToSpeech(ctx, status -> main.post(() -> {
            if (stopped) return;
            if (status != TextToSpeech.SUCCESS) {
                listener.onUnavailable(R.string.voice_unavailable);
                stop();
                return;
            }
            setUpVoice();
            checkLanguage();
        }));
    }

    private void setUpVoice() {
        Voice chosen = null;
        try {
            if (tts.getVoices() != null) {
                for (Voice v : tts.getVoices()) {
                    if ("en".equals(v.getLocale().getLanguage()) && !v.isNetworkConnectionRequired()) {
                        chosen = v;
                        break;
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Some engines throw while listing voices; fall back to the locale.
        }
        if (chosen != null) tts.setVoice(chosen); else tts.setLanguage(locale);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String utteranceId) { }
            @Override public void onDone(String utteranceId) { main.post(() -> onSpoken(utteranceId)); }
            @Override public void onError(String utteranceId) { main.post(() -> onSpoken(utteranceId)); }
        });
    }

    private void checkLanguage() {
        recognizerIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
        // On-device only. createSpeechRecognizer is never used: it may send audio to a server.
        sr = SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx);
        sr.setRecognitionListener(recognitionListener);
        sr.checkRecognitionSupport(recognizerIntent, ctx.getMainExecutor(), new RecognitionSupportCallback() {
            @Override
            public void onSupportResult(@NonNull RecognitionSupport support) {
                if (stopped) return;
                String tag = locale.toLanguageTag();
                if (matches(support.getInstalledOnDeviceLanguages(), tag)) {
                    ask(0);
                } else if (matches(support.getSupportedOnDeviceLanguages(), tag)) {
                    sr.triggerModelDownload(recognizerIntent);
                    listener.onUnavailable(R.string.voice_downloading);
                    stop();
                } else {
                    listener.onUnavailable(R.string.voice_unavailable_lang);
                    stop();
                }
            }

            @Override
            public void onError(int error) {
                if (stopped) return;
                listener.onUnavailable(R.string.voice_unavailable);
                stop();
            }
        });
    }

    /** Exact tag match, or the same language (an installed "en-US" model serves "en-GB" prompts). */
    private static boolean matches(List<String> langs, String tag) {
        if (langs == null) return false;
        String lang = Locale.forLanguageTag(tag).getLanguage();
        for (String l : langs) {
            if (l.equalsIgnoreCase(tag) || Locale.forLanguageTag(l).getLanguage().equals(lang)) return true;
        }
        return false;
    }

    private void ask(int i) {
        if (stopped) return;
        index = i;
        retries = 0;
        if (index >= questions.size()) {
            speak(ctx.getString(R.string.voice_done), UTT_DONE);
            return;
        }
        String id = questions.get(index);
        listener.onQuestionStarted(id);
        speak(spokenPrompt(id), "q" + index);
    }

    private void speak(String text, String utteranceId) {
        if (stopped || tts == null) return;
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId);
    }

    private void onSpoken(String utteranceId) {
        if (stopped || utteranceId == null) return;
        if (UTT_EMERGENCY.equals(utteranceId)) {
            stop();
        } else if (UTT_DONE.equals(utteranceId)) {
            listener.onFinished();
            stop();
        } else if (UTT_RETRY.equals(utteranceId) || utteranceId.equals("q" + index)) {
            listen();
        }
    }

    private void listen() {
        if (stopped || sr == null || index >= questions.size()) return;
        sr.startListening(recognizerIntent);
        listener.onListening(questions.get(index));
    }

    private void noMatch() {
        if (stopped) return;
        if (retries == 0) {
            retries = 1;
            speak(ctx.getString(R.string.voice_retry), UTT_RETRY);
        } else {
            listener.onNeedTap(questions.get(index));
            ask(index + 1);
        }
    }

    private void handleResults(Bundle results) {
        if (stopped || index >= questions.size()) return;
        String id = questions.get(index);
        List<String> candidates = results == null ? null : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        boolean ambiguous = false;
        if (candidates != null) {
            for (String c : candidates) {
                VoiceAnswerParser.Result r = VoiceAnswerParser.parse(id, c);
                if (r == null) continue;
                if (r.ambiguous) {
                    ambiguous = true;
                    continue;
                }
                listener.onHeard(id, c, r.value);
                if (CheckInQuestions.BREATH.equals(id) && r.value == CheckInTriage.BREATH_REST) {
                    // Never continue past an emergency answer.
                    listener.onEmergency();
                    speak(ctx.getString(R.string.ci_emergency), UTT_EMERGENCY);
                } else {
                    ask(index + 1);
                }
                return;
            }
        }
        if (ambiguous) {
            // Two different answers were heard: safety beats convenience, so ask for a tap.
            listener.onNeedTap(id);
            ask(index + 1);
        } else {
            noMatch();
        }
    }

    private final RecognitionListener recognitionListener = new RecognitionListener() {
        @Override public void onReadyForSpeech(Bundle params) { }
        @Override public void onBeginningOfSpeech() { }
        @Override public void onRmsChanged(float rmsdB) { }
        @Override public void onBufferReceived(byte[] buffer) { }
        @Override public void onEndOfSpeech() { }
        @Override public void onPartialResults(Bundle partialResults) { }
        @Override public void onEvent(int eventType, Bundle params) { }

        @Override
        public void onResults(Bundle results) {
            main.post(() -> handleResults(results));
        }

        @Override
        public void onError(int error) {
            main.post(() -> {
                if (stopped) return;
                if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    noMatch();
                } else {
                    listener.onUnavailable(R.string.voice_error);
                    stop();
                }
            });
        }
    };

    /** Idempotent. Releases the recognizer and the speech engine. */
    public void stop() {
        if (stopped && sr == null && tts == null) return;
        stopped = true;
        if (sr != null) {
            try {
                sr.cancel();
                sr.destroy();
            } catch (RuntimeException ignored) {
                // Already released by the system.
            }
            sr = null;
        }
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
    }
}
