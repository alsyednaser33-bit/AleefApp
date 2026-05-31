/**
 * هاي الشغلة الثقيلة لشاشة النطق — TTS، ميكروفون، تعرّف صوت عربي، وتقييم الطفل.
 * ما تربط واجهة بنفسها؛ PronunciationActivity تعطيها البطاقات والنصوص وتستدعي selectLetter.
 * إذا نطق منيح بتلون البطاقة أخضر وتشغّل تصفيق؛ إذا لا أحمر ورسالة حاول مرة ثانية.
 */
package com.aleefapp;

import android.Manifest;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognitionService;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.TextUtils;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import com.aleefapp.auth.AppwriteLetterStatsManager;
import com.google.android.material.card.MaterialCardView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * متحكّم النطق والاختبار — يمسك دورة: تعليمات صوتية → استماع → حكم → إحصائية.
 */
public class PronunciationController {

    /** رقم طلب إذن RECORD_AUDIO من الـ Activity */
    public static final int REQ_RECORD_TEST = 4401;

    /** كم ملي ثانية نستمع قبل ما نوقف المRecognizer */
    private static final int LISTEN_MS = 5500;
    /** سكوت بعد تعليمات TTS قبل ما نفتح الميك */
    private static final int AFTER_TTS_SILENCE_MS = 750;
    /** إذا الـ recognizer علّق بعد stopListening — نكمّل التقييم */
    private static final int STUCK_RECOGNIZER_FINISH_MS = 3000;
    /** معرّف جملة «قول الحرف» في TTS */
    private static final String UTT_TTS_INSTRUCT = "ttsInstructPron";
    /** معرّف نطق الحرف كمثال */
    private static final String UTT_TTS_DEMO = "pronounceLetter";
    /** معرّف جملة الحكم (ممتاز / حاول) */
    private static final String UTT_VERDICT = "ttsVerdictFeedback";
    /** إذن الميكروفون */
    private static final String PERMISSION = Manifest.permission.RECORD_AUDIO;

    /** الـ Activity اللي فيها الشاشة — للـ permissions والنصوص */
    private final FragmentActivity activity;
    /** بطاقة «اسمع النطق الصحيح» */
    private MaterialCardView cardPronunciation;
    /** بطاقة اختبار نطق الطفل */
    private MaterialCardView cardPronunciationTest;
    /** تلميح تحت بطاقة النموذج */
    private TextView tvPronunciationHint;
    /** نتيجة الاختبار والنص المسموع */
    private TextView tvPronunciationTestResult;
    /** محرك النطق العربي */
    private TextToSpeech tts;
    /** هل TTS جاهز يتكلم */
    private boolean ttsReady;
    /** الحرف المختار حالياً */
    private String selectedLetterForTts;
    /** فهرس الحرف لإحصائيات Appwrite */
    private int selectedLetterIndex = -1;
    /** محرك التعرّف على الكلام */
    private SpeechRecognizer speechRecognizer;
    /** Handler للواجهة والمؤقتات */
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    /** مؤقت إيقاف الاستماع بعد LISTEN_MS */
    private Runnable stopListenRunnable;
    /** هل في جلسة اختبار شغّالة */
    private boolean listeningSessionActive;
    /** ننتظر onResults بعد stopListening */
    private boolean awaitingFinishAfterStop;
    /** لو الـ recognizer ما رد — نكمّل التقييم يدوياً */
    private final Runnable stuckRecognizerFinishRunnable = () -> {
        if (awaitingFinishAfterStop && listeningSessionActive) {
            awaitingFinishAfterStop = false;
            finishEvaluateFromSpeech();
        }
    };
    /** آخر نتيجة نهائية من المحرك */
    private volatile String lastFinalHeard;
    /** آخر نتيجة جزئية أثناء الكلام */
    private volatile String lastPartialHeard;
    /** رسالة خطأ مفهومة من mapSpeechError */
    private volatile String lastSpeechEngineHint;
    /** نعطي feedback مرة واحدة بس — ما نكرر */
    private final AtomicBoolean testFeedbackOnce = new AtomicBoolean(false);

    /**
     * يبني المتحكّم ويربطه بالـ Activity.
     */
    public PronunciationController(@NonNull FragmentActivity activity) {
        this.activity = activity;
    }

    /**
     * يربط البطاقات والنصوص ويشغّل TTS ويحط الضغط على البطاقتين.
     */
    public void bindViews(
            MaterialCardView cardPronunciation,
            MaterialCardView cardPronunciationTest,
            TextView tvPronunciationHint,
            TextView tvPronunciationTestResult) {
        this.cardPronunciation = cardPronunciation;
        this.cardPronunciationTest = cardPronunciationTest;
        this.tvPronunciationHint = tvPronunciationHint;
        this.tvPronunciationTestResult = tvPronunciationTestResult;

        initTextToSpeech();
        cardPronunciation.setOnClickListener(v -> playPronunciation());
        cardPronunciationTest.setOnClickListener(v -> startPronunciationTest());
    }

    /**
     * يختار حرف بدون فهرس — للإحصائيات ما تنحسب.
     */
    public void selectLetter(String letter) {
        selectLetter(letter, -1);
    }

    /**
     * يحدّد الحرف والفهرس ويعيد ضبط البطاقة ويخفي نتيجة الاختبار القديمة.
     */
    public void selectLetter(String letter, int letterIndex) {
        selectedLetterForTts = letter;
        selectedLetterIndex = letterIndex;
        if (tvPronunciationHint != null) {
            tvPronunciationHint.setText(
                    activity.getString(R.string.pronunciation_card_hint, letter,
                            ArabicLetters.spokenLetterName(letter)));
        }
        resetKidPronunciationCard();
        clearResultViewForNewTest();
    }

    /**
     * إذا المستخدم وافق على الميك — نكمل الاختبار؛ إذا لا Toast.
     */
    public void onRequestPermissionsResult(int requestCode, @NonNull int[] grantResults) {
        if (requestCode == REQ_RECORD_TEST && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startPronunciationTest();
        } else if (requestCode == REQ_RECORD_TEST) {
            Toast.makeText(activity, R.string.speech_need_mic, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * لازم من onDestroy — يوقف TTS والتعرّف ويشيل المؤقتات.
     */
    public void release() {
        cancelListenAndTts();
        if (speechRecognizer != null) {
            speechRecognizer.destroy();
            speechRecognizer = null;
        }
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
        mainHandler.removeCallbacksAndMessages(null);
    }

    /**
     * يهيّئ TTS عربي ويربط onDone لتعليمات الاختبار عشان بعدين نفتح الميك.
     */
    private void initTextToSpeech() {
        tts = new TextToSpeech(activity.getApplicationContext(), status -> {
            if (status != TextToSpeech.SUCCESS) {
                ttsReady = false;
                return;
            }
            Locale ar = new Locale("ar");
            int lr = tts.setLanguage(ar);
            if (lr == TextToSpeech.LANG_MISSING_DATA || lr == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.getDefault());
            }
            ttsReady = true;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {
                    }

                    @Override
                    public void onDone(String utteranceId) {
                        if (UTT_TTS_INSTRUCT.equals(utteranceId)) {
                            mainHandler.postDelayed(PronunciationController.this::beginListenAfterTts,
                                    AFTER_TTS_SILENCE_MS);
                        }
                    }

                    @Override
                    public void onError(String utteranceId) {
                        if (UTT_TTS_INSTRUCT.equals(utteranceId)) {
                            mainHandler.postDelayed(PronunciationController.this::beginListenAfterTts,
                                    AFTER_TTS_SILENCE_MS);
                        }
                    }
                });
            }
        });
    }

    /**
     * بطاقة النموذج — ينطق اسم الحرف (ألف، باء...).
     */
    private void playPronunciation() {
        if (selectedLetterForTts == null || selectedLetterForTts.isEmpty()) {
            return;
        }
        if (tts == null || !ttsReady) {
            Toast.makeText(activity, R.string.tts_error, Toast.LENGTH_SHORT).show();
            return;
        }
        String demo = ArabicLetters.spokenLetterName(selectedLetterForTts);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            tts.speak(demo, TextToSpeech.QUEUE_FLUSH, null, UTT_TTS_DEMO);
        } else {
            tts.speak(demo, TextToSpeech.QUEUE_FLUSH, null);
        }
    }

    /**
     * يبدأ اختبار النطق: إذن ميك → تعليمات TTS → استماع → تقييم.
     */
    private void startPronunciationTest() {
        if (selectedLetterForTts == null || selectedLetterForTts.isEmpty()) {
            Toast.makeText(activity, R.string.speech_select_letter, Toast.LENGTH_SHORT).show();
            return;
        }
        if (ContextCompat.checkSelfPermission(activity, PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(activity, new String[]{PERMISSION}, REQ_RECORD_TEST);
            return;
        }
        if (listeningSessionActive) {
            return;
        }
        if (tts == null || !ttsReady) {
            Toast.makeText(activity, R.string.tts_error, Toast.LENGTH_LONG).show();
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
            Toast.makeText(activity, R.string.speech_error, Toast.LENGTH_LONG).show();
            return;
        }
        ensureSpeechRecognizer();
        cancelListenAndTts();
        resetKidPronunciationCard();
        awaitingFinishAfterStop = false;
        mainHandler.removeCallbacks(stuckRecognizerFinishRunnable);
        listeningSessionActive = true;
        testFeedbackOnce.set(false);
        lastFinalHeard = "";
        lastPartialHeard = "";
        lastSpeechEngineHint = "";
        clearResultViewForNewTest();
        String phrase = activity.getString(R.string.speak_tts_instruct);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            tts.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, UTT_TTS_INSTRUCT);
        } else {
            tts.speak(phrase, TextToSpeech.QUEUE_FLUSH, null);
            mainHandler.postDelayed(this::beginListenAfterTts, 1200);
        }
    }

    /**
     * يخفي نص النتيجة قبل اختبار جديد.
     */
    private void clearResultViewForNewTest() {
        if (tvPronunciationTestResult == null) {
            return;
        }
        tvPronunciationTestResult.animate().cancel();
        tvPronunciationTestResult.setVisibility(View.INVISIBLE);
    }

    /**
     * Intent جاهز للتعرّف — لغة ar ونتائج جزئية.
     */
    private Intent buildLetterRecognitionIntent() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar");
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 8);
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        return i;
    }

    /**
     * يفضّل خدمة Google للتعرّف إذا موجودة على الجهاز.
     */
    private ComponentName resolveRecognitionServiceComponent() {
        PackageManager pm = activity.getPackageManager();
        Intent probe = new Intent(RecognitionService.SERVICE_INTERFACE);
        List<ResolveInfo> services = pm.queryIntentServices(probe, PackageManager.MATCH_DEFAULT_ONLY);
        if (services == null || services.isEmpty()) {
            return null;
        }
        for (ResolveInfo ri : services) {
            if (ri.serviceInfo == null) {
                continue;
            }
            String pkg = ri.serviceInfo.packageName;
            if (pkg != null && pkg.toLowerCase(Locale.US).contains("google")) {
                return new ComponentName(pkg, ri.serviceInfo.name);
            }
        }
        ResolveInfo first = services.get(0);
        if (first.serviceInfo != null) {
            return new ComponentName(first.serviceInfo.packageName, first.serviceInfo.name);
        }
        return null;
    }

    /**
     * ينشئ SpeechRecognizer مرة واحدة مع RecognitionListener كامل.
     */
    private void ensureSpeechRecognizer() {
        if (speechRecognizer == null) {
            ComponentName cn = resolveRecognitionServiceComponent();
            if (cn != null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(activity, cn);
            } else {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(activity);
            }
            speechRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                }

                @Override
                public void onBeginningOfSpeech() {
                }

                @Override
                public void onRmsChanged(float rmsdB) {
                }

                @Override
                public void onBufferReceived(byte[] buffer) {
                }

                @Override
                public void onEndOfSpeech() {
                }

                @Override
                public void onError(int error) {
                    lastSpeechEngineHint = mapSpeechError(error);
                    finishAfterStopIfPending();
                }

                @Override
                public void onResults(Bundle results) {
                    if (results != null) {
                        ArrayList<String> list = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                        if (list != null && !list.isEmpty()) {
                            lastFinalHeard = TextUtils.join("  |  ", list);
                        }
                    }
                    finishAfterStopIfPending();
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                    if (partialResults == null) {
                        return;
                    }
                    ArrayList<String> list = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (list != null && !list.isEmpty()) {
                        lastPartialHeard = TextUtils.join("  |  ", list);
                    }
                }

                @Override
                public void onEvent(int eventType, Bundle params) {
                }
            });
        }
    }

    /** يرجّع لون وحركة بطاقة الاختبار للوضع الافتراضي */
    private void resetKidPronunciationCard() {
        if (cardPronunciationTest != null) {
            cardPronunciationTest.setCardBackgroundColor(
                    ContextCompat.getColor(activity, R.color.letter_card_default));
            cardPronunciationTest.animate().cancel();
            cardPronunciationTest.setScaleX(1f);
            cardPronunciationTest.setScaleY(1f);
            cardPronunciationTest.setRotation(0f);
        }
    }

    /** بطاقة خضراء — نجاح */
    private void applyKidSuccessCard() {
        if (cardPronunciationTest != null) {
            cardPronunciationTest.setCardBackgroundColor(
                    ContextCompat.getColor(activity, R.color.kid_card_success));
        }
    }

    /** بطاقة حمراء — محاولة غلط */
    private void applyKidWrongCard() {
        if (cardPronunciationTest != null) {
            cardPronunciationTest.setCardBackgroundColor(
                    ContextCompat.getColor(activity, R.color.kid_card_error));
        }
    }

    /** تكبير بسيط للبطاقة — احتفال للطفل */
    private void runCelebrateAnimation() {
        if (cardPronunciationTest == null) {
            return;
        }
        View v = cardPronunciationTest;
        v.animate().cancel();
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.animate()
                .scaleX(1.09f)
                .scaleY(1.09f)
                .setDuration(220)
                .withEndAction(
                        () -> v.animate()
                                .scaleX(1f)
                                .scaleY(1f)
                                .setDuration(220)
                                .start())
                .start();
    }

    /**
     * إذا صح: تصفيق ثم TTS حكم؛ إذا لا أو ما سمع: حكم مباشرة.
     */
    private void playApplauseThenVerdictTts(boolean hasHeardText, boolean correct) {
        if (!correct || !hasHeardText || tts == null || !ttsReady) {
            speakVerdictTts(hasHeardText, correct);
            return;
        }
        try {
            MediaPlayer mp = MediaPlayer.create(activity, R.raw.applause);
            if (mp != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    mp.setAudioAttributes(
                            new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_GAME)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                    .build());
                }
                mp.setOnCompletionListener(m -> {
                    try {
                        m.release();
                    } catch (Exception ignored) {
                    }
                    speakVerdictTts(hasHeardText, correct);
                });
                mp.start();
                return;
            }
        } catch (Exception ignored) {
        }
        speakVerdictTts(hasHeardText, correct);
    }

    /**
     * بعد ما TTS خلّص التعليمات — نفتح الميك ونبدأ الاستماع.
     */
    private void beginListenAfterTts() {
        if (!listeningSessionActive) {
            return;
        }
        if (ContextCompat.checkSelfPermission(activity, PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            endTestSession();
            return;
        }
        showListeningUi();
        Intent i = buildLetterRecognitionIntent();
        if (speechRecognizer == null) {
            endTestSession();
            return;
        }
        try {
            speechRecognizer.startListening(i);
        } catch (Exception e) {
            endTestSession();
            Toast.makeText(activity, R.string.speech_error, Toast.LENGTH_LONG).show();
            return;
        }
        scheduleStopListenRunnable(true);
    }

    /**
     * لما المحرك يرجع نتيجة بعد stop — نكمّل التقييم.
     */
    private void finishAfterStopIfPending() {
        if (!awaitingFinishAfterStop || !listeningSessionActive) {
            return;
        }
        awaitingFinishAfterStop = false;
        mainHandler.removeCallbacks(stuckRecognizerFinishRunnable);
        finishEvaluateFromSpeech();
    }

    /**
     * مؤقت LISTEN_MS — بعدين stopListening ونتوقع onResults.
     */
    private void scheduleStopListenRunnable(boolean stopSpeechRecognizer) {
        mainHandler.removeCallbacks(stuckRecognizerFinishRunnable);
        if (stopListenRunnable != null) {
            mainHandler.removeCallbacks(stopListenRunnable);
        }
        stopListenRunnable = () -> {
            if (stopSpeechRecognizer && speechRecognizer != null) {
                try {
                    awaitingFinishAfterStop = true;
                    speechRecognizer.stopListening();
                    mainHandler.removeCallbacks(stuckRecognizerFinishRunnable);
                    mainHandler.postDelayed(stuckRecognizerFinishRunnable, STUCK_RECOGNIZER_FINISH_MS);
                } catch (Exception ignored) {
                    awaitingFinishAfterStop = false;
                }
            }
        };
        mainHandler.postDelayed(stopListenRunnable, LISTEN_MS);
    }

    /** يعرض «نستمع...» بلون استماع */
    private void showListeningUi() {
        if (tvPronunciationTestResult == null) {
            return;
        }
        tvPronunciationTestResult.setVisibility(View.VISIBLE);
        tvPronunciationTestResult.setText(R.string.pronunciation_listening);
        tvPronunciationTestResult.setTextColor(ContextCompat.getColor(activity, R.color.result_listening));
        tvPronunciationTestResult.setAlpha(0f);
        tvPronunciationTestResult.setScaleX(0.9f);
        tvPronunciationTestResult.setScaleY(0.9f);
        tvPronunciationTestResult.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(250).start();
    }

    /**
     * قلب الاختبار: نقارن المسموع مع ArabicLetters ونسجّل إحصائية ونلوّن وننطق الحكم.
     */
    private void finishEvaluateFromSpeech() {
        if (!listeningSessionActive) {
            return;
        }
        if (!testFeedbackOnce.compareAndSet(false, true)) {
            return;
        }
        endTestSession();
        String glyph = selectedLetterForTts != null ? selectedLetterForTts : "؟";
        String spokenExpected = ArabicLetters.spokenLetterName(glyph);
        String rawFinal = lastFinalHeard != null ? lastFinalHeard.trim() : "";
        String rawPartial = lastPartialHeard != null ? lastPartialHeard.trim() : "";
        String raw = !rawFinal.isEmpty() ? rawFinal : rawPartial;

        String heardForDisplay;
        if (!raw.isEmpty()) {
            heardForDisplay = raw;
        } else {
            StringBuilder sb = new StringBuilder(activity.getString(R.string.speech_transcript_empty));
            String hint = lastSpeechEngineHint != null ? lastSpeechEngineHint.trim() : "";
            if (!hint.isEmpty()) {
                sb.append('\n').append(hint);
            }
            heardForDisplay = sb.toString();
        }

        boolean hasHeardText = !raw.isEmpty();
        boolean correct = hasHeardText && ArabicLetters.heardMatchesExpected(raw, glyph, spokenExpected);
        if (correct) {
            applyKidSuccessCard();
            runCelebrateAnimation();
        } else {
            applyKidWrongCard();
        }
        String verdictLine;
        if (!hasHeardText) {
            verdictLine = activity.getString(R.string.pronunciation_verdict_unknown);
        } else if (correct) {
            verdictLine = activity.getString(R.string.pronunciation_verdict_ok);
        } else {
            verdictLine = activity.getString(R.string.pronunciation_verdict_bad);
        }

        String full = activity.getString(
                R.string.speech_transcript_block,
                heardForDisplay,
                glyph,
                spokenExpected,
                verdictLine);
        int verdictColor = !hasHeardText
                ? R.color.result_listening
                : (correct ? R.color.result_success : R.color.result_retry);
        animateHeardTranscript(full, verdictColor);
        playApplauseThenVerdictTts(hasHeardText, correct);
        if (selectedLetterIndex >= 0) {
            // عشان الإحصائية: بس إذا سمعنا وطلع صح نزيد ✓ — غير هيك ✗
            boolean countAsCorrect = hasHeardText && correct;
            AppwriteLetterStatsManager.getInstance(activity)
                    .recordAttempt(glyph, selectedLetterIndex, countAsCorrect);
        }
    }

    /** جملة صوتية للحكم — ممتاز أو حاول مرة ثانية */
    private void speakVerdictTts(boolean hasHeardText, boolean correct) {
        if (tts == null || !ttsReady || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return;
        }
        String phrase;
        if (!hasHeardText) {
            phrase = activity.getString(R.string.pronunciation_result_retry);
        } else if (correct) {
            phrase = activity.getString(R.string.pronunciation_verdict_ok_tts);
        } else {
            phrase = activity.getString(R.string.pronunciation_verdict_bad_tts);
        }
        tts.speak(phrase, TextToSpeech.QUEUE_ADD, null, UTT_VERDICT);
    }

    /** يحوّل كود خطأ المحرك لرسالة عربية للطفل/الأهل */
    private String mapSpeechError(int error) {
        switch (error) {
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
            case SpeechRecognizer.ERROR_NETWORK:
                return activity.getString(R.string.speech_err_network);
            case SpeechRecognizer.ERROR_AUDIO:
                return activity.getString(R.string.speech_err_audio);
            case SpeechRecognizer.ERROR_SERVER:
                return activity.getString(R.string.speech_err_server);
            case SpeechRecognizer.ERROR_CLIENT:
                return activity.getString(R.string.speech_err_client);
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return activity.getString(R.string.speech_err_timeout);
            case SpeechRecognizer.ERROR_NO_MATCH:
                return activity.getString(R.string.speech_err_no_match);
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                return activity.getString(R.string.speech_err_busy);
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return activity.getString(R.string.speech_err_permissions);
            default:
                return activity.getString(R.string.speech_err_other, error);
        }
    }

    /** يطفّي علم جلسة الاستماع ويشيل المؤقتات */
    private void endTestSession() {
        listeningSessionActive = false;
        awaitingFinishAfterStop = false;
        mainHandler.removeCallbacks(stuckRecognizerFinishRunnable);
        if (stopListenRunnable != null) {
            mainHandler.removeCallbacks(stopListenRunnable);
            stopListenRunnable = null;
        }
    }

    /** يوقف كل شي شغّال قبل اختبار جديد أو release */
    private void cancelListenAndTts() {
        awaitingFinishAfterStop = false;
        mainHandler.removeCallbacks(stuckRecognizerFinishRunnable);
        if (stopListenRunnable != null) {
            mainHandler.removeCallbacks(stopListenRunnable);
            stopListenRunnable = null;
        }
        if (tts != null) {
            tts.stop();
        }
        if (speechRecognizer != null) {
            try {
                speechRecognizer.stopListening();
            } catch (Exception ignored) {
            }
        }
    }

    /** أنيميشن ظهور نص «سمعنا كذا — الحكم كذا» */
    private void animateHeardTranscript(String fullText, int verdictColorResId) {
        if (tvPronunciationTestResult == null) {
            return;
        }
        final TextView tv = tvPronunciationTestResult;
        tv.setVisibility(View.VISIBLE);
        tv.setText(fullText);
        tv.setTextColor(ContextCompat.getColor(activity, verdictColorResId));
        tv.animate().cancel();
        tv.setAlpha(0f);
        tv.setScaleX(0.95f);
        tv.setScaleY(0.95f);
        tv.setTranslationY(12f);
        tv.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(420)
                .setInterpolator(new OvershootInterpolator(0.7f))
                .start();
    }
}
