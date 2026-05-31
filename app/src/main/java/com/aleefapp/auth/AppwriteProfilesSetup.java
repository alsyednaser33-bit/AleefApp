/**
 * إعداد مجموعة profiles على Appwrite — إذا مش موجودة هسه بننشئها.
 * شغلة تلقائية من MainActivity بخيط خلفي؛ المستخدم ما يحس فيها.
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
 * كلاس ثابت — يتأكد إن collection البروفايلات والحقول جاهزة على السيرفر.
 */
public final class AppwriteProfilesSetup {

    /** تاغ اللوق لهالشغلة */
    private static final String TAG = "AleefProfilesSetup";

    /** مفتاح API — نفس اللي في AppwriteAuthManager */
    private static final String API_KEY = AppwriteAuthManager.API_KEY;

    /** علم: جرّبنا الإعداد مرة — ما نكرر كل فتح */
    private static volatile boolean attempted;

    private AppwriteProfilesSetup() {
    }

    /**
     * يشغّل ensureProfilesCollection بخيط منفصل — ما يعلّق الواجهة.
     */
    public static void ensureProfilesCollectionAsync() {
        if (attempted) {
            return;
        }
        attempted = true;
        new Thread(AppwriteProfilesSetup::ensureProfilesCollection, "appwrite-profiles-setup").start();
    }

    /**
     * يتحقق من المجموعة؛ إذا مش موجودة ينشئها ويضيف الحقول (userId، email، صورة...).
     */
    public static boolean ensureProfilesCollection() {
        try {
            OkHttpClient client = new OkHttpClient.Builder()
                    .connectTimeout(8, TimeUnit.SECONDS)
                    .readTimeout(12, TimeUnit.SECONDS)
                    .build();

            String collectionUrl = AppwriteAuthManager.BASE_URL + "/databases/"
                    + AppwriteAuthManager.DATABASE_ID + "/collections/"
                    + AppwriteAuthManager.PROFILES_COLLECTION_ID;

            Request get = apiRequest(collectionUrl).get().build();
            try (Response resp = client.newCall(get).execute()) {
                if (resp.code() == 200) {
                    ensureAttributes(client, collectionUrl);
                    Log.i(TAG, "profiles collection ready");
                    return true;
                }
                Log.w(TAG, "profiles collection missing code=" + resp.code());
            }

            // المجموعة مش موجودة — ننشئها
            JsonObject collection = new JsonObject();
            collection.addProperty("collectionId", AppwriteAuthManager.PROFILES_COLLECTION_ID);
            collection.addProperty("name", "User Profiles");
            collection.addProperty("documentSecurity", true);
            collection.add("permissions", JsonParser.parseString(
                    "[\"create(\\\"users\\\")\",\"read(\\\"users\\\")\",\"update(\\\"users\\\")\",\"delete(\\\"users\\\")\"]"));

            Request create = apiRequest(AppwriteAuthManager.BASE_URL + "/databases/"
                    + AppwriteAuthManager.DATABASE_ID + "/collections")
                    .post(RequestBody.create(collection.toString(), MediaType.parse("application/json")))
                    .build();

            try (Response resp = client.newCall(create).execute()) {
                if (!resp.isSuccessful() && resp.code() != 409) {
                    Log.e(TAG, "create collection failed code=" + resp.code()
                            + " body=" + readBody(resp));
                    return false;
                }
            }

            ensureAttributes(client, collectionUrl);
            Log.i(TAG, "profiles collection created");
            return true;
        } catch (Exception e) {
            Log.e(TAG, "ensureProfilesCollection failed", e);
            return false;
        }
    }

    /**
     * يضيف حقول نصية للمجموعة — userId، email، name، روابط الصورة، base64.
     */
    private static void ensureAttributes(OkHttpClient client, String collectionUrl) throws Exception {
        addStringAttr(client, collectionUrl, "userId", 64, true);
        addStringAttr(client, collectionUrl, "email", 320, false);
        addStringAttr(client, collectionUrl, "name", 128, false);
        addStringAttr(client, collectionUrl, "profileImageUrl", 1024, false);
        addStringAttr(client, collectionUrl, "profileFileId", 64, false);
        addStringAttr(client, collectionUrl, "profileImageBase64", 65535, false);
    }

    /**
     * طلب إنشاء حقل string واحد — 409 يعني موجود أصلاً ومنيح.
     */
    private static void addStringAttr(OkHttpClient client, String collectionUrl,
                                      String key, int size, boolean required) throws Exception {
        JsonObject body = new JsonObject();
        body.addProperty("key", key);
        body.addProperty("size", size);
        body.addProperty("required", required);

        Request req = apiRequest(collectionUrl + "/attributes/string")
                .post(RequestBody.create(body.toString(), MediaType.parse("application/json")))
                .build();
        try (Response resp = client.newCall(req).execute()) {
            // 409 = already exists
            if (!resp.isSuccessful() && resp.code() != 409) {
                readBody(resp);
            }
        }
    }

    /**
     * يبني Request.Builder مع هيدرات Appwrite المشروع والمفتاح.
     */
    private static Request.Builder apiRequest(String url) {
        return new Request.Builder()
                .url(url)
                .addHeader("Content-Type", "application/json")
                .addHeader("X-Appwrite-Project", AppwriteAuthManager.PROJECT_ID)
                .addHeader("X-Appwrite-Key", API_KEY);
    }

    /**
     * يقرأ جسم الرد كـ UTF-8 — للّوق والأخطاء.
     */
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
