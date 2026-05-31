/**
 * إعداد مجموعة letter_stats على Appwrite — إحصائيات نطق كل حرف.
 * نفس فكرة profiles: مرة واحدة بخيط خلفي من MainActivity.
 */
package com.aleefapp.auth;

import android.util.Log;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * يتأكد إن collection إحصائيات الحروف موجودة وبحقولها الصحيحة.
 */
public final class AppwriteLetterStatsSetup {

    private static final String TAG = "AleefLetterStatsSetup";
    /** معرّف المجموعة على السيرفر */
    public static final String COLLECTION_ID = "letter_stats";

    private static final String API_KEY = AppwriteAuthManager.API_KEY;
    /** ما نكرر المحاولة كل مرة */
    private static volatile boolean attempted;

    private AppwriteLetterStatsSetup() {
    }

    /**
     * تشغيل غير متزامن لـ ensureCollection.
     */
    public static void ensureCollectionAsync() {
        if (attempted) {
            return;
        }
        attempted = true;
        new Thread(AppwriteLetterStatsSetup::ensureCollection, "letter-stats-setup").start();
    }

    /**
     * GET للمجموعة؛ إن فشلت ننشئها ونضيف userId، letter، letterIndex، correctCount، wrongCount.
     */
    public static boolean ensureCollection() {
        try {
            OkHttpClient client = new OkHttpClient.Builder()
                    .connectTimeout(8, TimeUnit.SECONDS)
                    .readTimeout(12, TimeUnit.SECONDS)
                    .build();

            String collectionUrl = AppwriteAuthManager.BASE_URL + "/databases/"
                    + AppwriteAuthManager.DATABASE_ID + "/collections/" + COLLECTION_ID;

            Request get = apiRequest(collectionUrl).get().build();
            try (Response resp = client.newCall(get).execute()) {
                if (resp.code() == 200) {
                    ensureAttributes(client, collectionUrl);
                    Log.i(TAG, "letter_stats collection ready");
                    return true;
                }
                Log.w(TAG, "letter_stats missing code=" + resp.code());
            }

            JsonObject collection = new JsonObject();
            collection.addProperty("collectionId", COLLECTION_ID);
            collection.addProperty("name", "Letter Listening Stats");
            collection.addProperty("documentSecurity", true);
            collection.add("permissions", JsonParser.parseString(
                    "[\"create(\\\"users\\\")\",\"read(\\\"users\\\")\","
                            + "\"update(\\\"users\\\")\",\"delete(\\\"users\\\")\"]"));

            Request create = apiRequest(AppwriteAuthManager.BASE_URL + "/databases/"
                    + AppwriteAuthManager.DATABASE_ID + "/collections")
                    .post(RequestBody.create(collection.toString(), MediaType.parse("application/json")))
                    .build();

            try (Response resp = client.newCall(create).execute()) {
                if (!resp.isSuccessful() && resp.code() != 409) {
                    Log.e(TAG, "create letter_stats failed code=" + resp.code()
                            + " body=" + readBody(resp));
                    return false;
                }
            }

            ensureAttributes(client, collectionUrl);
            Log.i(TAG, "letter_stats collection created");
            return true;
        } catch (Exception e) {
            Log.e(TAG, "ensureCollection failed", e);
            return false;
        }
    }

    /**
     * حقول المستند: معرّف المستخدم، الحرف، الفهرس، عدادات صح/غلط.
     */
    private static void ensureAttributes(OkHttpClient client, String collectionUrl) throws Exception {
        addStringAttr(client, collectionUrl, "userId", 64, true);
        addStringAttr(client, collectionUrl, "letter", 8, true);
        addIntegerAttr(client, collectionUrl, "letterIndex", true);
        addIntegerAttr(client, collectionUrl, "correctCount", false);
        addIntegerAttr(client, collectionUrl, "wrongCount", false);
    }

    /**
     * حقل نصي في المجموعة.
     */
    private static void addStringAttr(OkHttpClient client, String collectionUrl,
                                      String key, int size, boolean required) throws Exception {
        JsonObject body = new JsonObject();
        body.addProperty("key", key);
        body.addProperty("size", size);
        body.addProperty("required", required);
        postAttr(client, collectionUrl + "/attributes/string", body);
    }

    /**
     * حقل رقم صحيح مع حد أدنى 0.
     */
    private static void addIntegerAttr(OkHttpClient client, String collectionUrl,
                                       String key, boolean required) throws Exception {
        JsonObject body = new JsonObject();
        body.addProperty("key", key);
        body.addProperty("required", required);
        body.addProperty("min", 0);
        body.addProperty("max", 999999);
        body.addProperty("default", 0);
        postAttr(client, collectionUrl + "/attributes/integer", body);
    }

    /**
     * POST لإنشاء attribute — يتجاهل 409 (موجود).
     */
    private static void postAttr(OkHttpClient client, String url, JsonObject body) throws Exception {
        Request req = apiRequest(url)
                .post(RequestBody.create(body.toString(), MediaType.parse("application/json")))
                .build();
        try (Response resp = client.newCall(req).execute()) {
            if (!resp.isSuccessful() && resp.code() != 409) {
                readBody(resp);
            }
        }
    }

    private static Request.Builder apiRequest(String url) {
        return new Request.Builder()
                .url(url)
                .addHeader("Content-Type", "application/json")
                .addHeader("X-Appwrite-Project", AppwriteAuthManager.PROJECT_ID)
                .addHeader("X-Appwrite-Key", API_KEY);
    }

    private static String readBody(Response response) throws Exception {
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
