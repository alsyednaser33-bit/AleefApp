/**
 * مدير إحصائيات نطق الحروف — يحفظ صح/غلط محلياً (SharedPreferences) ويزامن مع Appwrite.
 * أي محاولة من شاشة النطق بتمرّ من recordAttempt؛ الهوم والشبكة بيقرأوا computeSummary.
 */
package com.aleefapp.auth;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.aleefapp.model.LetterProgressSummary;
import com.aleefapp.model.LetterStats;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Singleton — كاش بالذاكرة + prefs + طلبات HTTP للسحابة على خيط واحد.
 */
public class AppwriteLetterStatsManager {

    private static final String TAG = "AleefLetterStats";
    /** اسم ملف التفضيلات المحلية */
    private static final String PREFS = "aleef_letter_stats";

    /** النسخة الوحيدة من المدير */
    private static AppwriteLetterStatsManager instance;

    /** سياق التطبيق — ما نمسك Activity */
    private final Context appContext;
    /** تخزين العدادات على الجهاز */
    private final SharedPreferences prefs;
    /** عميل HTTP لـ Appwrite */
    private final OkHttpClient client;
    /** خيط واحد لكل عمليات الشبكة — ما نتداخل الطلبات */
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    /** كاش سريع حسب letterIndex */
    private final Map<Integer, LetterStats> cache = new HashMap<>();

    private AppwriteLetterStatsManager(Context context) {
        appContext = context.getApplicationContext();
        prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        client = new OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .build();
    }

    /**
     * يرجّع الـ singleton — أول مرة يبنيه من الـ context.
     */
    public static synchronized AppwriteLetterStatsManager getInstance(Context context) {
        if (instance == null) {
            instance = new AppwriteLetterStatsManager(context);
        }
        return instance;
    }

    /**
     * إحصائية حرف من الكاش أو من prefs إذا لسه ما حمّلناها.
     */
    @NonNull
    public LetterStats getStats(int letterIndex, @NonNull String letter) {
        LetterStats stats = cache.get(letterIndex);
        if (stats != null) {
            return stats;
        }
        stats = loadLocal(letterIndex, letter);
        cache.put(letterIndex, stats);
        return stats;
    }

    /**
     * نسخة من الكاش الحالي — للقراءة فقط تقريباً.
     */
    @NonNull
    public Map<Integer, LetterStats> getAllCached() {
        return new HashMap<>(cache);
    }

    /**
     * يحسب: متعلّمة (✓ أكثر)، قيد التعلّم (محاولات بدون تفوّق)، متبقية (بدون محاولات).
     */
    @NonNull
    public LetterProgressSummary computeSummary(@NonNull String[] letters) {
        int learned = 0;
        int inProgress = 0;
        int remaining = 0;
        for (int i = 0; i < letters.length; i++) {
            LetterStats stats = getStats(i, letters[i]);
            if (stats.totalAttempts() == 0) {
                remaining++;
            } else if (stats.dominance() > 0) {
                learned++;
            } else {
                inProgress++;
            }
        }
        return new LetterProgressSummary(learned, inProgress, remaining, letters.length);
    }

    /**
     * يصفّر كل المحاولات محلياً وفي Appwrite — بعدين يستدعي onComplete إن وُجد.
     */
    public void resetAllAttempts(@NonNull String[] letters, @Nullable Runnable onComplete) {
        executor.execute(() -> {
            for (int i = 0; i < letters.length; i++) {
                LetterStats zero = new LetterStats(letters[i], i, 0, 0);
                cache.put(i, zero);
                saveLocal(zero);
            }
            deleteAllFromCloud(letters.length);
            Log.i(TAG, "all letter stats reset");
            if (onComplete != null) {
                onComplete.run();
            }
        });
    }

    /**
     * يحذف مستندات السحابة لكل فهرس — بس إذا المستخدم مسجّل دخول.
     */
    private void deleteAllFromCloud(int letterCount) {
        String userId = AppwriteAuthManager.getInstance(appContext).getUserId();
        if (userId == null) {
            return;
        }
        for (int i = 0; i < letterCount; i++) {
            deleteCloudDocument(userId, i);
        }
    }

    /**
     * DELETE لمستند واحد userId_index.
     */
    private void deleteCloudDocument(String userId, int letterIndex) {
        try {
            String docUrl = AppwriteAuthManager.BASE_URL + "/databases/"
                    + AppwriteAuthManager.DATABASE_ID + "/collections/"
                    + AppwriteLetterStatsSetup.COLLECTION_ID + "/documents/"
                    + documentId(userId, letterIndex);
            Request delete = new Request.Builder()
                    .url(docUrl)
                    .delete()
                    .addHeader("X-Appwrite-Project", AppwriteAuthManager.PROJECT_ID)
                    .addHeader("X-Appwrite-Key", AppwriteAuthManager.API_KEY)
                    .build();
            try (Response resp = client.newCall(delete).execute()) {
                if (resp.isSuccessful() || resp.code() == 404) {
                    Log.d(TAG, "deleted stats doc idx=" + letterIndex);
                } else {
                    Log.w(TAG, "delete failed idx=" + letterIndex + " code=" + resp.code());
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "deleteCloudDocument failed idx=" + letterIndex, e);
        }
    }

    /**
     * تسجيل محاولة استماع — يُحدّث محلياً فوراً ثم يُزامِن مع Appwrite بالخلفية.
     */
    public void recordAttempt(@NonNull String letter, int letterIndex, boolean correct) {
        LetterStats stats = getStats(letterIndex, letter);
        if (correct) {
            stats.correctCount++;
        } else {
            stats.wrongCount++;
        }
        saveLocal(stats);
        Log.d(TAG, "record letter=" + letter + " idx=" + letterIndex
                + " correct=" + correct + " → ✓" + stats.correctCount + " ✗" + stats.wrongCount);

        executor.execute(() -> syncToCloud(stats.letterIndex, stats.letter));
    }

    /**
     * يجلب من السحابة على الخيط — onComplete يُنفَّذ بعد ما يخلص (حتى لو فشل).
     */
    public void loadFromCloud(@Nullable Runnable onComplete) {
        executor.execute(() -> {
            fetchFromCloud();
            if (onComplete != null) {
                onComplete.run();
            }
        });
    }

    /**
     * يملأ الكاش من prefs لكل الحروف — قبل عرض الشبكة أو الهوم.
     */
    public void preloadLocal(@NonNull String[] letters) {
        cache.clear();
        for (int i = 0; i < letters.length; i++) {
            cache.put(i, loadLocal(i, letters[i]));
        }
    }

    /**
     * GET كل مستندات المستخدم — دمج مع المحلي (ناخذ الأكبر) ثم sync إذا المحلي أعلى.
     */
    private void fetchFromCloud() {
        String userId = AppwriteAuthManager.getInstance(appContext).getUserId();
        if (userId == null) {
            return;
        }
        try {
            HttpUrl url = HttpUrl.parse(AppwriteAuthManager.BASE_URL + "/databases/"
                    + AppwriteAuthManager.DATABASE_ID + "/collections/"
                    + AppwriteLetterStatsSetup.COLLECTION_ID + "/documents").newBuilder()
                    .addQueryParameter("queries[]",
                            "equal(\"userId\",\"" + userId + "\")")
                    .addQueryParameter("limit", "28")
                    .build();

            Request request = new Request.Builder()
                    .url(url)
                    .get()
                    .addHeader("X-Appwrite-Project", AppwriteAuthManager.PROJECT_ID)
                    .addHeader("X-Appwrite-Key", AppwriteAuthManager.API_KEY)
                    .build();

            try (Response response = client.newCall(request).execute()) {
                String body = readBody(response);
                if (!response.isSuccessful()) {
                    Log.w(TAG, "fetch failed code=" + response.code() + " body=" + body);
                    return;
                }
                JsonObject json = JsonParser.parseString(body).getAsJsonObject();
                if (!json.has("documents") || !json.get("documents").isJsonArray()) {
                    return;
                }
                JsonArray docs = json.getAsJsonArray("documents");
                for (int i = 0; i < docs.size(); i++) {
                    JsonObject doc = docs.get(i).getAsJsonObject();
                    String docId = doc.has("$id") ? doc.get("$id").getAsString() : "";
                    int idx = parseLetterIndex(docId, userId);
                    if (idx < 0 && doc.has("letterIndex")) {
                        idx = doc.get("letterIndex").getAsInt();
                    }
                    if (idx < 0) {
                        continue;
                    }
                    String letter = doc.has("letter") ? doc.get("letter").getAsString() : "";
                    int cloudCorrect = doc.has("correctCount") ? doc.get("correctCount").getAsInt() : 0;
                    int cloudWrong = doc.has("wrongCount") ? doc.get("wrongCount").getAsInt() : 0;

                    LetterStats local = cache.get(idx);
                    if (local == null) {
                        local = loadLocal(idx, letter);
                    }
                    // دمج: ما نخسر محاولات — ناخذ max بين سحابة وجهاز
                    int mergedCorrect = Math.max(cloudCorrect, local.correctCount);
                    int mergedWrong = Math.max(cloudWrong, local.wrongCount);
                    String mergedLetter = letter.isEmpty() ? local.letter : letter;

                    LetterStats merged = new LetterStats(mergedLetter, idx, mergedCorrect, mergedWrong);
                    cache.put(idx, merged);
                    saveLocal(merged);

                    if (mergedCorrect > cloudCorrect || mergedWrong > cloudWrong) {
                        syncToCloud(idx, mergedLetter);
                    }
                }
                Log.i(TAG, "loaded " + docs.size() + " letter stat documents");
            }
        } catch (Exception e) {
            Log.e(TAG, "fetchFromCloud failed", e);
        }
    }

    /**
     * PATCH مستند؛ إذا 404 نعمل POST إنشاء — بمفتاح API.
     */
    private void syncToCloud(int letterIndex, @NonNull String letter) {
        LetterStats stats = getStats(letterIndex, letter);
        String userId = AppwriteAuthManager.getInstance(appContext).getUserId();
        if (userId == null) {
            Log.w(TAG, "sync skipped — not logged in");
            return;
        }
        String docId = documentId(userId, letterIndex);
        try {
            JsonObject data = new JsonObject();
            data.addProperty("userId", userId);
            data.addProperty("letter", stats.letter);
            data.addProperty("correctCount", stats.correctCount);
            data.addProperty("wrongCount", stats.wrongCount);

            String docUrl = AppwriteAuthManager.BASE_URL + "/databases/"
                    + AppwriteAuthManager.DATABASE_ID + "/collections/"
                    + AppwriteLetterStatsSetup.COLLECTION_ID + "/documents/" + docId;

            JsonObject patchBody = new JsonObject();
            patchBody.add("data", data);

            Request patch = new Request.Builder()
                    .url(docUrl)
                    .patch(RequestBody.create(patchBody.toString(),
                            MediaType.parse("application/json; charset=utf-8")))
                    .addHeader("X-Appwrite-Project", AppwriteAuthManager.PROJECT_ID)
                    .addHeader("X-Appwrite-Key", AppwriteAuthManager.API_KEY)
                    .build();

            try (Response patchResp = client.newCall(patch).execute()) {
                if (patchResp.isSuccessful()) {
                    Log.i(TAG, "✅ stats updated doc=" + docId);
                    return;
                }
                if (patchResp.code() != 404) {
                    Log.e(TAG, "PATCH failed code=" + patchResp.code() + " " + readBody(patchResp));
                    return;
                }
            }

            // مستند جديد — POST
            JsonObject createBody = new JsonObject();
            createBody.addProperty("documentId", docId);
            createBody.add("data", data);
            createBody.add("permissions", JsonParser.parseString(
                    "[\"read(\\\"user:" + userId + "\\\")\","
                            + "\"update(\\\"user:" + userId + "\\\")\","
                            + "\"delete(\\\"user:" + userId + "\\\")\"]"));

            String collectionUrl = AppwriteAuthManager.BASE_URL + "/databases/"
                    + AppwriteAuthManager.DATABASE_ID + "/collections/"
                    + AppwriteLetterStatsSetup.COLLECTION_ID + "/documents";

            Request post = new Request.Builder()
                    .url(collectionUrl)
                    .post(RequestBody.create(createBody.toString(),
                            MediaType.parse("application/json; charset=utf-8")))
                    .addHeader("X-Appwrite-Project", AppwriteAuthManager.PROJECT_ID)
                    .addHeader("X-Appwrite-Key", AppwriteAuthManager.API_KEY)
                    .build();

            try (Response createResp = client.newCall(post).execute()) {
                String body = readBody(createResp);
                if (createResp.isSuccessful()) {
                    Log.i(TAG, "✅ stats created doc=" + docId);
                } else {
                    Log.e(TAG, "POST failed code=" + createResp.code() + " " + body);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "syncToCloud failed", e);
        }
    }

    /**
     * معرّف مستند ثابت: userId_رقم_الحرف.
     */
    private static String documentId(String userId, int letterIndex) {
        return userId + "_" + letterIndex;
    }

    /**
     * يستخرج رقم الحرف من معرّف المستند userId_index.
     */
    private static int parseLetterIndex(@NonNull String docId, @NonNull String userId) {
        String prefix = userId + "_";
        if (!docId.startsWith(prefix)) {
            return -1;
        }
        try {
            return Integer.parseInt(docId.substring(prefix.length()));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * مفتاح prefs: guest أو userId + index + c/w.
     */
    private String localKey(int index, String field) {
        String userId = AppwriteAuthManager.getInstance(appContext).getUserId();
        String prefix = userId != null ? userId : "guest";
        return prefix + "_" + index + "_" + field;
    }

    /**
     * يقرأ correct و wrong من SharedPreferences.
     */
    private LetterStats loadLocal(int letterIndex, String letter) {
        int correct = prefs.getInt(localKey(letterIndex, "c"), 0);
        int wrong = prefs.getInt(localKey(letterIndex, "w"), 0);
        return new LetterStats(letter, letterIndex, correct, wrong);
    }

    /**
     * يكتب العدادات على prefs — commit فوري.
     */
    private void saveLocal(LetterStats stats) {
        prefs.edit()
                .putInt(localKey(stats.letterIndex, "c"), stats.correctCount)
                .putInt(localKey(stats.letterIndex, "w"), stats.wrongCount)
                .commit();
    }

    private static String readBody(Response response) throws IOException {
        if (response.body() == null) {
            return "";
        }
        try (InputStream in = response.body().byteStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return out.toString("UTF-8");
        }
    }
}
