/**
 * مدير مصادقة Appwrite من التطبيق — بريد، كلمة سر، جلسة، بروفايل، وصورة.
 * هاي الملف الأكبر: فيه تسجيل، دخول، خروج، رفع صورة، ومزامنة مستند profiles.
 */
package com.aleefapp.auth;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Singleton يتكلم مع Appwrite — الجلسة محلية والرفع بـ API Key كثير.
 * الأقسام: جلسة → صورة محلية/تنزيل → تسجيل/دخول/خروج → رفع → sync/load → مساعدات.
 */
public class AppwriteAuthManager {

    private static final String TAG = "AleefAuth";

    /** عنوان API Appwrite */
    public static final String BASE_URL = "https://fra.cloud.appwrite.io/v1";
    /** معرّف المشروع */
    public static final String PROJECT_ID = "690734bc0034595cbe30";
    /** قاعدة البيانات AppDb */
    public static final String DATABASE_ID = "690c636c0009a7a26d4d";
    /** مجموعة مستندات البروفايل */
    public static final String PROFILES_COLLECTION_ID = "profiles";
    /** مفتاح سيرفر — لإنشاء collections ورفع ملفات وتعديل مستندات */
    public static final String API_KEY = "standard_55e5353102cba8e43418c5c1f0435284559e883254f11642c1665d7cd05f5acd093ee597e4d6a28a3524b2d90a868fb83113b9f6175193b03dbd700c61cf9583a30862da2422a4542d450296438927372ea0a202b4bb9aec4a7f680188e44e14e1a49f0976d35791d024c7f8631aec361ff3176a53adcc9065e3fcc2d97802a2";

    /** bucket قديم — مش مستخدم فعلياً على السيرفر */
    public static final String USER_FILES_BUCKET_ID = "69056d1b001eba1f06eb";
    /** bucket صور البروفايل الفعّال */
    public static final String PROFILE_BUCKET_ID = "690c63a1003078449867";

    /** ترتيب المحاولات للرفع — هسه bucket واحد بس */
    private static final String[] UPLOAD_BUCKET_IDS = {
            PROFILE_BUCKET_ID
    };

    private static final String PREFS = "aleef_auth_prefs";
    /** توكن الجلسة — مش $id */
    private static final String KEY_SESSION = "session_secret";
    private static final String KEY_USER_ID = "user_id";
    private static final String KEY_EMAIL = "email";
    private static final String KEY_NAME = "name";
    /** معرّف ملف الصورة في Storage */
    private static final String KEY_PROFILE_FILE_ID = "profile_file_id";
    private static final String KEY_PROFILE_BUCKET_ID = "profile_bucket_id";
    private static final String KEY_PROFILE_IMAGE_URL = "profile_image_url";
    /** مفتاح base64 داخل account prefs */
    private static final String PREFS_AVATAR_KEY = "profileAvatar";
    /** حد آمن لـ base64 في prefs — عشان ما يكسر السيرفر */
    private static final int CLOUD_PREF_MAX_BYTES = 28000;

    /** النسخة الوحيدة */
    private static AppwriteAuthManager instance;

    private final Context appContext;
    private final SharedPreferences prefs;
    private final OkHttpClient client;

    /**
     * نتيجة أي عملية شبكة — نجاح + رسالة للـ Toast.
     */
    public static class AuthResult {
        public final boolean success;
        public final String message;

        AuthResult(boolean success, String message) {
            this.success = success;
            this.message = message;
        }
    }

    /** بناء خاص — استخدم getInstance */
    private AppwriteAuthManager(Context context) {
        appContext = context.getApplicationContext();
        prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        client = new OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .writeTimeout(12, TimeUnit.SECONDS)
                .build();
    }

    /** Singleton — أول استدعاء يبني المدير */
    public static synchronized AppwriteAuthManager getInstance(Context context) {
        if (instance == null) {
            instance = new AppwriteAuthManager(context);
        }
        return instance;
    }

    // ─── قسم: الجلسة والقراءة المحلية ───

    /** هل في session_secret محفوظ؟ */
    public boolean isLoggedIn() {
        String session = getSessionSecret();
        return session != null && !session.isEmpty();
    }

    /** توكن الجلسة لطلبات X-Appwrite-Session */
    @Nullable
    public String getSessionSecret() {
        return prefs.getString(KEY_SESSION, null);
    }

    /** @deprecated استخدم getSessionSecret */
    @Nullable
    public String getSessionId() {
        return getSessionSecret();
    }

    /** معرّف المستخدم من prefs */
    @Nullable
    public String getUserId() {
        return prefs.getString(KEY_USER_ID, null);
    }

    @Nullable
    public String getEmail() {
        return prefs.getString(KEY_EMAIL, null);
    }

    @Nullable
    public String getName() {
        return prefs.getString(KEY_NAME, null);
    }

    /** رابط تنزيل آخر صورة من Storage */
    @Nullable
    public String getProfileImageUrl() {
        return prefs.getString(KEY_PROFILE_IMAGE_URL, null);
    }

    /** هل في ملف avatar على الجهاز؟ */
    public boolean hasLocalAvatar() {
        return ProfileImageHelper.hasLocalAvatar(appContext);
    }

    public File getLocalAvatarFile() {
        return ProfileImageHelper.localAvatarFile(appContext);
    }

    /** يحفظ JPEG محلياً بدون شبكة */
    public AuthResult saveLocalAvatar(@NonNull byte[] jpegBytes) {
        try {
            ProfileImageHelper.saveLocalAvatar(appContext, jpegBytes);
            return new AuthResult(true, "تم حفظ الصورة محلياً");
        } catch (Exception e) {
            return new AuthResult(false, e.getMessage() != null ? e.getMessage() : "تعذّر حفظ الصورة");
        }
    }

    // ─── قسم: تنزيل الصورة (Storage ثم account prefs) ───

    /**
     * يحاول Storage أولاً؛ إذا فشل يجيب base64 من prefs الحساب.
     */
    public AuthResult downloadAvatarToLocal() {
        String fileId = prefs.getString(KEY_PROFILE_FILE_ID, null);
        String session = getSessionSecret();
        String bucketId = prefs.getString(KEY_PROFILE_BUCKET_ID, PROFILE_BUCKET_ID);
        if (fileId != null && !fileId.isEmpty() && session != null) {
            AuthResult fromStorage = downloadAvatarFromStorage(bucketId, fileId, session);
            if (fromStorage.success) {
                return fromStorage;
            }
            Log.w(TAG, "storage avatar download failed: " + fromStorage.message);
        }
        return downloadAvatarFromAccountPrefs();
    }

    /** GET ملف من bucket بجلسة المستخدم */
    private AuthResult downloadAvatarFromStorage(String bucketId, String fileId, String session) {
        try {
            String url = buildFileDownloadUrl(bucketId, fileId);
            Request request = new Request.Builder()
                    .url(url)
                    .get()
                    .addHeader("X-Appwrite-Project", PROJECT_ID)
                    .addHeader("X-Appwrite-Session", session)
                    .build();
            try (Response response = client.newCall(request).execute()) {
                if (!response.isSuccessful() || response.body() == null) {
                    return new AuthResult(false, parseError(readBody(response)));
                }
                byte[] bytes = response.body().bytes();
                ProfileImageHelper.saveLocalAvatar(appContext, bytes);
                return new AuthResult(true, "تم تحميل الصورة");
            }
        } catch (Exception e) {
            return new AuthResult(false, e.getMessage() != null ? e.getMessage() : "تعذّر تحميل الصورة");
        }
    }

    /** GET /account ويستخرج profileAvatar من prefs */
    private AuthResult downloadAvatarFromAccountPrefs() {
        String session = getSessionSecret();
        if (session == null) {
            return new AuthResult(false, "لا توجد جلسة");
        }
        try {
            Request request = authGet(BASE_URL + "/account");
            try (Response response = client.newCall(request).execute()) {
                String responseBody = readBody(response);
                if (!response.isSuccessful()) {
                    return new AuthResult(false, parseError(responseBody));
                }
                return saveAvatarFromAccountJson(responseBody);
            }
        } catch (Exception e) {
            return new AuthResult(false, e.getMessage() != null ? e.getMessage() : "تعذّر تحميل الصورة");
        }
    }

    /** يفك base64 من JSON الحساب ويحفظ محلياً */
    private AuthResult saveAvatarFromAccountJson(String accountJson) {
        try {
            JsonObject json = JsonParser.parseString(accountJson).getAsJsonObject();
            if (!json.has("prefs") || !json.get("prefs").isJsonObject()) {
                return new AuthResult(false, "لا توجد صورة في السحابة");
            }
            JsonObject userPrefs = json.getAsJsonObject("prefs");
            if (!userPrefs.has(PREFS_AVATAR_KEY)) {
                return new AuthResult(false, "لا توجد صورة في السحابة");
            }
            String b64 = userPrefs.get(PREFS_AVATAR_KEY).getAsString();
            if (b64 == null || b64.isEmpty()) {
                return new AuthResult(false, "لا توجد صورة في السحابة");
            }
            byte[] bytes = Base64.decode(b64, Base64.NO_WRAP);
            if (bytes.length == 0) {
                return new AuthResult(false, "صورة السحابة فارغة");
            }
            ProfileImageHelper.saveLocalAvatar(appContext, bytes);
            Log.i(TAG, "loaded avatar from account prefs bytes=" + bytes.length);
            return new AuthResult(true, "تم تحميل الصورة من السحابة");
        } catch (Exception e) {
            return new AuthResult(false, e.getMessage() != null ? e.getMessage() : "تعذّر قراءة الصورة");
        }
    }

    // ─── قسم: التسجيل وتسجيل الدخول والخروج ───

    /**
     * POST حساب جديد ثم login تلقائي وsyncProfileDocument.
     */
    public AuthResult register(@NonNull String name, @NonNull String email, @NonNull String password) {
        try {
            String userId = UUID.randomUUID().toString().replace("-", "").substring(0, 20);
            JsonObject body = new JsonObject();
            body.addProperty("userId", userId);
            body.addProperty("email", email.trim());
            body.addProperty("password", password);
            body.addProperty("name", name.trim());

            Request request = new Request.Builder()
                    .url(BASE_URL + "/account")
                    .post(RequestBody.create(body.toString(), MediaType.parse("application/json")))
                    .addHeader("Content-Type", "application/json")
                    .addHeader("X-Appwrite-Project", PROJECT_ID)
                    .build();

            try (Response response = client.newCall(request).execute()) {
                String responseBody = readBody(response);
                if (!response.isSuccessful()) {
                    return new AuthResult(false, parseError(responseBody));
                }
            }

            AuthResult loginResult = login(email, password);
            if (loginResult.success) {
                prefs.edit().putString(KEY_NAME, name.trim()).commit();
                syncProfileDocument();
            }
            return loginResult;
        } catch (Exception e) {
            return new AuthResult(false, e.getMessage() != null ? e.getMessage() : "خطأ في التسجيل");
        }
    }

    /**
     * جلسة بريد/كلمة سر — يحفظ التوكن ويجيب الحساب ويحمّل/يزامن البروفايل.
     */
    public AuthResult login(@NonNull String email, @NonNull String password) {
        try {
            JsonObject body = new JsonObject();
            body.addProperty("email", email.trim());
            body.addProperty("password", password);

            Request request = new Request.Builder()
                    .url(BASE_URL + "/account/sessions/email")
                    .post(RequestBody.create(body.toString(), MediaType.parse("application/json")))
                    .addHeader("Content-Type", "application/json")
                    .addHeader("X-Appwrite-Project", PROJECT_ID)
                    .build();

            try (Response response = client.newCall(request).execute()) {
                String responseBody = readBody(response);
                if (!response.isSuccessful()) {
                    return new AuthResult(false, parseError(responseBody));
                }

                JsonObject json = JsonParser.parseString(responseBody).getAsJsonObject();
                String sessionSecret = extractSessionToken(json, response);
                String userId = json.has("userId") ? json.get("userId").getAsString() : null;

                if (sessionSecret == null || sessionSecret.isEmpty()) {
                    Log.e(TAG, "login: no session token in response");
                    return new AuthResult(false, "لم تُرجَع جلسة صالحة من الخادم");
                }
                Log.d(TAG, "login: session token length=" + sessionSecret.length());

                prefs.edit()
                        .putString(KEY_SESSION, sessionSecret)
                        .putString(KEY_USER_ID, userId)
                        .putString(KEY_EMAIL, email.trim())
                        .commit();

                AuthResult refresh = refreshAccount();
                if (!refresh.success) {
                    clearLocalSession();
                    return new AuthResult(false, refresh.message);
                }

                loadProfileDocument();
                syncProfileDocument();
                return new AuthResult(true, "تم تسجيل الدخول بنجاح");
            }
        } catch (Exception e) {
            clearLocalSession();
            return new AuthResult(false, e.getMessage() != null ? e.getMessage() : "خطأ في تسجيل الدخول");
        }
    }

    /** يحذف الجلسة من السيرفر ويمسح prefs والصورة المحلية */
    public AuthResult logout() {
        String session = getSessionSecret();
        if (session != null) {
            try {
                Request request = new Request.Builder()
                        .url(BASE_URL + "/account/sessions/current")
                        .delete()
                        .addHeader("X-Appwrite-Project", PROJECT_ID)
                        .addHeader("X-Appwrite-Session", session)
                        .build();
                client.newCall(request).execute().close();
            } catch (Exception ignored) {
            }
        }
        clearLocalSession();
        return new AuthResult(true, "تم تسجيل الخروج");
    }

    /** GET /account — يحدّث الاسم والإيميل ويحاول يجيب الصورة من prefs */
    public AuthResult refreshAccount() {
        String session = getSessionSecret();
        if (session == null) {
            return new AuthResult(false, "لا توجد جلسة");
        }
        try {
            Request request = authGet(BASE_URL + "/account");

            try (Response response = client.newCall(request).execute()) {
                String responseBody = readBody(response);
                if (!response.isSuccessful()) {
                    if (response.code() == 401) {
                        clearLocalSession();
                    }
                    return new AuthResult(false, parseError(responseBody));
                }
                JsonObject json = JsonParser.parseString(responseBody).getAsJsonObject();
                String name = json.has("name") ? json.get("name").getAsString() : "";
                String email = json.has("email") ? json.get("email").getAsString() : "";
                String userId = json.has("$id") ? json.get("$id").getAsString() : getUserId();
                prefs.edit()
                        .putString(KEY_NAME, name)
                        .putString(KEY_EMAIL, email)
                        .putString(KEY_USER_ID, userId)
                        .commit();
                saveAvatarFromAccountJson(responseBody);
                return new AuthResult(true, "تم تحديث الحساب");
            }
        } catch (Exception e) {
            return new AuthResult(false, e.getMessage() != null ? e.getMessage() : "خطأ في جلب الحساب");
        }
    }

    /** PATCH اسم الحساب ثم sync مستند profiles */
    public AuthResult updateName(@NonNull String name) {
        String session = getSessionSecret();
        if (session == null) {
            return new AuthResult(false, "يجب تسجيل الدخول أولاً");
        }
        try {
            JsonObject body = new JsonObject();
            body.addProperty("name", name.trim());

            Request request = new Request.Builder()
                    .url(BASE_URL + "/account/name")
                    .patch(RequestBody.create(body.toString(), MediaType.parse("application/json")))
                    .addHeader("Content-Type", "application/json")
                    .addHeader("X-Appwrite-Project", PROJECT_ID)
                    .addHeader("X-Appwrite-Session", session)
                    .build();

            try (Response response = client.newCall(request).execute()) {
                String responseBody = readBody(response);
                if (!response.isSuccessful()) {
                    return new AuthResult(false, parseError(responseBody));
                }
                prefs.edit().putString(KEY_NAME, name.trim()).commit();
                syncProfileDocument();
                return new AuthResult(true, "تم تحديث الاسم");
            }
        } catch (Exception e) {
            return new AuthResult(false, e.getMessage() != null ? e.getMessage() : "خطأ في تحديث الاسم");
        }
    }

    // ─── قسم: رفع الصورة (محلي → Storage → DB → prefs) ───

    /**
     * يحفظ محلياً فوراً، بعدين Storage بـ API Key، بعدين مستند profiles، وبعدين account/prefs.
     */
    public AuthResult uploadProfileImage(@NonNull byte[] imageData, @NonNull String fileName,
                                         @NonNull String mimeType) {
        String userId = getUserId();
        if (userId == null) {
            return new AuthResult(false, "يجب تسجيل الدخول أولاً");
        }
        if (imageData.length == 0) {
            return new AuthResult(false, "الصورة فارغة");
        }

        // 1. حفظ محلي أولاً
        try {
            ProfileImageHelper.saveLocalAvatar(appContext, imageData);
            Log.i(TAG, "local avatar saved bytes=" + imageData.length);
        } catch (Exception e) {
            Log.e(TAG, "local avatar save failed", e);
            return new AuthResult(false, "تعذّر حفظ الصورة على الجهاز");
        }

        // 2. رفع إلى Storage bucket عبر API Key (bucket بدون صلاحيات users)
        boolean storageOk = false;
        String fileId = UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        for (String bucketId : UPLOAD_BUCKET_IDS) {
            AuthResult attempt = uploadToBucket(bucketId, fileId, fileName, mimeType, imageData, userId);
            if (attempt.success) {
                storageOk = true;
                Log.i(TAG, "storage upload ok bucket=" + bucketId);
                break;
            }
            Log.w(TAG, "bucket upload failed bucket=" + bucketId + " msg=" + attempt.message);
        }

        // 3. حفظ في قاعدة البيانات عبر API Key (دائماً)
        String dbB64 = null;
        try {
            byte[] dbBytes = ProfileImageHelper.compressForCloudPref(imageData, CLOUD_PREF_MAX_BYTES);
            dbB64 = Base64.encodeToString(dbBytes, Base64.NO_WRAP);
        } catch (Exception e) {
            Log.e(TAG, "compress for db failed", e);
        }
        AuthResult dbSync = syncProfileDocument(dbB64);
        Log.d(TAG, "db sync result: " + dbSync.success + " " + dbSync.message);

        // 4. احتياط: account/prefs إذا كانت الجلسة متاحة
        String session = getSessionSecret();
        if (session != null) {
            AuthResult prefsUpload = uploadProfileImageToPrefs(imageData, session);
            Log.d(TAG, "prefs upload result: " + prefsUpload.success + " " + prefsUpload.message);
        }

        if (storageOk && dbSync.success) {
            return new AuthResult(true, "تم رفع الصورة بنجاح");
        }
        if (dbSync.success) {
            return new AuthResult(true, "تم حفظ الصورة في قاعدة البيانات");
        }
        if (storageOk) {
            return new AuthResult(true, "تم رفع الصورة للتخزين");
        }
        Log.e(TAG, "all cloud uploads failed — local avatar kept");
        return new AuthResult(true, "الصورة محفوظة محلياً — تعذّر رفعها للسحابة");
    }

    /** PATCH account/prefs بصورة مضغوطة base64 */
    private AuthResult uploadProfileImageToPrefs(byte[] imageData, String session) {
        try {
            byte[] cloudBytes = ProfileImageHelper.compressForCloudPref(imageData, CLOUD_PREF_MAX_BYTES);
            String b64 = Base64.encodeToString(cloudBytes, Base64.NO_WRAP);
            Log.d(TAG, "prefs upload attempt: original=" + imageData.length
                    + " cloud=" + cloudBytes.length + " b64=" + b64.length());

            // نقرأ prefs الحالية أولاً لنحافظ على بقية القيم
            JsonObject prefsData = new JsonObject();
            try (Response accountResp = client.newCall(authGet(BASE_URL + "/account")).execute()) {
                if (accountResp.isSuccessful()) {
                    JsonObject account = JsonParser.parseString(readBody(accountResp)).getAsJsonObject();
                    if (account.has("prefs") && account.get("prefs").isJsonObject()) {
                        prefsData = account.getAsJsonObject("prefs").deepCopy();
                    }
                }
            }
            prefsData.addProperty(PREFS_AVATAR_KEY, b64);
            JsonObject body = new JsonObject();
            body.add("prefs", prefsData);

            Request request = new Request.Builder()
                    .url(BASE_URL + "/account/prefs")
                    .patch(RequestBody.create(body.toString(), MediaType.parse("application/json")))
                    .addHeader("Content-Type", "application/json")
                    .addHeader("X-Appwrite-Project", PROJECT_ID)
                    .addHeader("X-Appwrite-Session", session)
                    .build();

            try (Response response = client.newCall(request).execute()) {
                String responseBody = readBody(response);
                Log.d(TAG, "prefs upload code=" + response.code());
                if (!response.isSuccessful()) {
                    Log.e(TAG, "prefs upload error=" + responseBody);
                    return new AuthResult(false, parseError(responseBody));
                }
                Log.i(TAG, "prefs upload ok b64_len=" + b64.length());
                return new AuthResult(true, "تم رفع الصورة إلى السحابة");
            }
        } catch (Exception e) {
            Log.e(TAG, "prefs upload exception", e);
            return new AuthResult(false, e.getMessage() != null ? e.getMessage() : "خطأ في رفع الصورة");
        }
    }

    /** POST multipart لـ Storage — صلاحيات read/update/delete للمستخدم */
    private AuthResult uploadToBucket(String bucketId, String fileId, String fileName, String mimeType,
                                      byte[] imageData, @NonNull String userId) {
        try {
            MultipartBody.Builder bodyBuilder = new MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("fileId", fileId)
                    .addFormDataPart("file", fileName,
                            RequestBody.create(imageData, MediaType.parse(mimeType)))
                    .addFormDataPart("permissions[]", "read(\"user:" + userId + "\")")
                    .addFormDataPart("permissions[]", "update(\"user:" + userId + "\")")
                    .addFormDataPart("permissions[]", "delete(\"user:" + userId + "\")");

            Request request = new Request.Builder()
                    .url(BASE_URL + "/storage/buckets/" + bucketId + "/files")
                    .post(bodyBuilder.build())
                    .addHeader("X-Appwrite-Project", PROJECT_ID)
                    .addHeader("X-Appwrite-Key", API_KEY)
                    .build();

            try (Response response = client.newCall(request).execute()) {
                String responseBody = readBody(response);
                Log.d(TAG, "upload bucket=" + bucketId + " code=" + response.code()
                        + " bytes=" + imageData.length);
                if (!response.isSuccessful()) {
                    Log.e(TAG, "upload error body=" + responseBody);
                    return new AuthResult(false, parseError(responseBody));
                }

                String savedFileId = fileId;
                try {
                    JsonObject json = JsonParser.parseString(responseBody).getAsJsonObject();
                    if (json.has("$id")) {
                        savedFileId = json.get("$id").getAsString();
                    }
                } catch (Exception ignored) {
                }

                String imageUrl = buildFileDownloadUrl(bucketId, savedFileId);
                prefs.edit()
                        .putString(KEY_PROFILE_FILE_ID, savedFileId)
                        .putString(KEY_PROFILE_BUCKET_ID, bucketId)
                        .putString(KEY_PROFILE_IMAGE_URL, imageUrl)
                        .commit();
                Log.i(TAG, "upload ok fileId=" + savedFileId);
                return new AuthResult(true, "تم رفع الصورة للتخزين");
            }
        } catch (Exception e) {
            Log.e(TAG, "upload exception", e);
            return new AuthResult(false, e.getMessage() != null ? e.getMessage() : "خطأ في رفع الصورة");
        }
    }

    /** رابط تنزيل عام مع project= */
    private static String buildFileDownloadUrl(String bucketId, String fileId) {
        return BASE_URL + "/storage/buckets/" + bucketId
                + "/files/" + fileId + "/download?project=" + PROJECT_ID;
    }

    // ─── قسم: مزامنة وتحميل مستند profiles ───

    /** sync بدون صورة base64 جديدة */
    public AuthResult syncProfileDocument() {
        return syncProfileDocument(null);
    }

    /**
     * PATCH مستند userId؛ إذا 404 نعمل POST — بيانات الاسم والإيميل والصورة.
     */
    public AuthResult syncProfileDocument(@Nullable String profileImageBase64) {
        String userId = getUserId();
        String session = getSessionSecret();

        Log.d(TAG, "syncProfileDocument: userId=" + userId
                + " hasSession=" + (session != null)
                + " hasImg=" + (profileImageBase64 != null));

        if (userId == null) {
            Log.w(TAG, "syncProfileDocument: no userId — skip");
            return new AuthResult(false, "لا يوجد مستخدم مسجّل");
        }

        try {
            // الحقول التي تُحفظ في المستند
            JsonObject data = new JsonObject();
            data.addProperty("userId", userId);
            data.addProperty("email", nullToEmpty(getEmail()));
            data.addProperty("name", nullToEmpty(getName()));
            data.addProperty("profileFileId", nullToEmpty(prefs.getString(KEY_PROFILE_FILE_ID, "")));
            String imageUrl = prefs.getString(KEY_PROFILE_IMAGE_URL, "");
            if (imageUrl != null && !imageUrl.isEmpty()) {
                data.addProperty("profileImageUrl", imageUrl);
            }
            if (profileImageBase64 != null && !profileImageBase64.isEmpty()) {
                data.addProperty("profileImageBase64", profileImageBase64);
            }

            String docUrl = BASE_URL + "/databases/" + DATABASE_ID
                    + "/collections/" + PROFILES_COLLECTION_ID
                    + "/documents/" + userId;

            // محاولة PATCH أولاً (تحديث المستند الموجود)
            JsonObject patchBody = new JsonObject();
            patchBody.add("data", data);

            Log.d(TAG, "syncProfileDocument PATCH → " + docUrl);
            Request patch = new Request.Builder()
                    .url(docUrl)
                    .patch(RequestBody.create(patchBody.toString(),
                            MediaType.parse("application/json; charset=utf-8")))
                    .addHeader("X-Appwrite-Project", PROJECT_ID)
                    .addHeader("X-Appwrite-Key", API_KEY)
                    .build();

            try (Response patchResp = client.newCall(patch).execute()) {
                String patchRespBody = readBody(patchResp);
                Log.d(TAG, "syncProfileDocument PATCH code=" + patchResp.code()
                        + " body=" + patchRespBody);

                if (patchResp.isSuccessful()) {
                    Log.i(TAG, "✅ profile document UPDATED in database");
                    return new AuthResult(true, "تم تحديث البروفايل في قاعدة البيانات");
                }

                if (patchResp.code() != 404) {
                    String errorMsg = parseError(patchRespBody);
                    Log.e(TAG, "❌ PATCH failed code=" + patchResp.code() + " msg=" + errorMsg);
                    return new AuthResult(false, errorMsg);
                }
            }

            // 404 → المستند غير موجود، أنشئه
            Log.d(TAG, "syncProfileDocument POST (create) → " + docUrl);
            JsonObject createBody = new JsonObject();
            createBody.addProperty("documentId", userId);
            createBody.add("data", data);
            createBody.add("permissions", JsonParser.parseString(
                    "[\"read(\\\"user:" + userId + "\\\")\","
                            + "\"update(\\\"user:" + userId + "\\\")\","
                            + "\"delete(\\\"user:" + userId + "\\\")\"]"));

            String collectionUrl = BASE_URL + "/databases/" + DATABASE_ID
                    + "/collections/" + PROFILES_COLLECTION_ID + "/documents";

            Request post = new Request.Builder()
                    .url(collectionUrl)
                    .post(RequestBody.create(createBody.toString(),
                            MediaType.parse("application/json; charset=utf-8")))
                    .addHeader("X-Appwrite-Project", PROJECT_ID)
                    .addHeader("X-Appwrite-Key", API_KEY)
                    .build();

            try (Response createResp = client.newCall(post).execute()) {
                String createRespBody = readBody(createResp);
                Log.d(TAG, "syncProfileDocument POST code=" + createResp.code()
                        + " body=" + createRespBody);

                if (createResp.isSuccessful()) {
                    Log.i(TAG, "✅ profile document CREATED in database");
                    return new AuthResult(true, "تم حفظ البروفايل في قاعدة البيانات");
                }

                String errorMsg = parseError(createRespBody);
                Log.e(TAG, "❌ POST failed code=" + createResp.code() + " msg=" + errorMsg);

                if (createRespBody.contains("collection_not_found")) {
                    Log.e(TAG, "⛔ مجموعة 'profiles' غير موجودة في قاعدة البيانات!"
                            + " أنشئها من Appwrite Console → Database → AppDb → Create Collection"
                            + " | collectionId=profiles");
                    return new AuthResult(false,
                            "مجموعة profiles غير موجودة في Appwrite — أنشئها من Console");
                }
                return new AuthResult(false, errorMsg);
            }
        } catch (Exception e) {
            Log.e(TAG, "syncProfileDocument exception", e);
            return new AuthResult(false, e.getMessage() != null ? e.getMessage() : "خطأ في حفظ البروفايل");
        }
    }

    /**
     * GET مستند profiles — يحدّث prefs ويفك profileImageBase64 لملف محلي.
     * ملاحظة: حقول المستند بالمستوى الأعلى مش داخل data.
     */
    public AuthResult loadProfileDocument() {
        String userId = getUserId();
        String session = getSessionSecret();
        Log.d(TAG, "loadProfileDocument: userId=" + userId + " hasSession=" + (session != null));

        if (userId == null) {
            Log.w(TAG, "loadProfileDocument: no userId — skip");
            return new AuthResult(false, "لا يوجد مستخدم");
        }
        try {
            String url = BASE_URL + "/databases/" + DATABASE_ID
                    + "/collections/" + PROFILES_COLLECTION_ID
                    + "/documents/" + userId;
            Log.d(TAG, "loadProfileDocument GET → " + url);

            Request dbGetReq = new Request.Builder()
                    .url(url)
                    .get()
                    .addHeader("X-Appwrite-Project", PROJECT_ID)
                    .addHeader("X-Appwrite-Key", API_KEY)
                    .build();

            try (Response response = client.newCall(dbGetReq).execute()) {
                String body = readBody(response);
                Log.d(TAG, "loadProfileDocument code=" + response.code()
                        + " body=" + body.substring(0, Math.min(200, body.length())));

                if (!response.isSuccessful()) {
                    Log.w(TAG, "loadProfileDocument failed code=" + response.code());
                    return new AuthResult(false, parseError(body));
                }

                // Appwrite 1.x: الحقول في المستوى الأعلى، وليس داخل "data"
                JsonObject doc = JsonParser.parseString(body).getAsJsonObject();
                SharedPreferences.Editor ed = prefs.edit();

                if (doc.has("name") && !doc.get("name").getAsString().isEmpty()) {
                    ed.putString(KEY_NAME, doc.get("name").getAsString());
                }
                if (doc.has("email") && !doc.get("email").getAsString().isEmpty()) {
                    ed.putString(KEY_EMAIL, doc.get("email").getAsString());
                }
                if (doc.has("profileFileId") && !doc.get("profileFileId").getAsString().isEmpty()) {
                    ed.putString(KEY_PROFILE_FILE_ID, doc.get("profileFileId").getAsString());
                }
                ed.commit();

                // استرداد الصورة من Base64 إذا كانت موجودة في المستند
                if (doc.has("profileImageBase64")) {
                    String b64 = doc.get("profileImageBase64").getAsString();
                    if (b64 != null && !b64.isEmpty()) {
                        try {
                            byte[] bytes = Base64.decode(b64, Base64.NO_WRAP);
                            if (bytes.length > 0) {
                                ProfileImageHelper.saveLocalAvatar(appContext, bytes);
                                Log.i(TAG, "✅ avatar loaded from database base64 bytes=" + bytes.length);
                            }
                        } catch (Exception e) {
                            Log.w(TAG, "failed to decode profileImageBase64", e);
                        }
                    }
                }

                Log.i(TAG, "✅ profile document loaded from database");
                return new AuthResult(true, "تم تحميل البروفايل");
            }
        } catch (Exception e) {
            Log.e(TAG, "loadProfileDocument exception", e);
            return new AuthResult(false, e.getMessage() != null ? e.getMessage() : "خطأ في تحميل البروفايل");
        }
    }

    // ─── قسم: الجلسة HTTP ومساعدات ───

    /** GET مع X-Appwrite-Session */
    private Request authGet(String url) {
        return new Request.Builder()
                .url(url)
                .get()
                .addHeader("X-Appwrite-Project", PROJECT_ID)
                .addHeader("X-Appwrite-Session", getSessionSecret())
                .build();
    }

    /**
     * يستخرج توكن الجلسة — secret أو X-Fallback-Cookies أو Set-Cookie (مش $id).
     */
    @Nullable
    private static String extractSessionToken(JsonObject json, Response response) {
        if (json.has("secret")) {
            String secret = json.get("secret").getAsString();
            if (secret != null && !secret.isEmpty()) {
                return secret;
            }
        }

        List<String> fallbackHeaders = response.headers("X-Fallback-Cookies");
        for (String header : fallbackHeaders) {
            try {
                JsonObject cookies = JsonParser.parseString(header).getAsJsonObject();
                String key = "a_session_" + PROJECT_ID;
                if (cookies.has(key)) {
                    String token = cookies.get(key).getAsString();
                    if (token != null && !token.isEmpty()) {
                        return token;
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "parse X-Fallback-Cookies failed", e);
            }
        }

        for (String cookie : response.headers("Set-Cookie")) {
            String token = parseSessionCookieValue(cookie);
            if (token != null && !token.isEmpty()) {
                return token;
            }
        }

        return null;
    }

    /** يparse قيمة a_session_PROJECT من Set-Cookie */
    @Nullable
    private static String parseSessionCookieValue(String setCookie) {
        String exactPrefix = "a_session_" + PROJECT_ID + "=";
        String legacyPrefix = "a_session_" + PROJECT_ID + "_legacy=";
        String raw = null;
        if (setCookie.startsWith(exactPrefix)) {
            raw = setCookie.substring(exactPrefix.length());
        } else if (setCookie.startsWith(legacyPrefix)) {
            raw = setCookie.substring(legacyPrefix.length());
        }
        if (raw == null) {
            return null;
        }
        int end = raw.indexOf(';');
        if (end > 0) {
            raw = raw.substring(0, end);
        }
        try {
            return URLDecoder.decode(raw, StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            return raw;
        }
    }

    /** رسائل عربية مفهومة لأخطاء قاعدة البيانات */
    private static String friendlyDatabaseError(String serverMessage) {
        if (serverMessage == null) {
            return "تعذّر الحفظ في قاعدة البيانات";
        }
        if (serverMessage.contains("collection_not_found")
                || serverMessage.contains("Collection with the requested ID")) {
            return "مجموعة profiles غير موجودة في AppDb — أنشئها من Appwrite Console";
        }
        if (serverMessage.contains("Unknown attribute")
                || serverMessage.contains("attribute")) {
            return "أضف حقل profileImageBase64 (String, 65535) في مجموعة profiles";
        }
        return friendlyUploadError(serverMessage);
    }

    /** رسائل عربية لأخطاء الرفع والـ bucket */
    private static String friendlyUploadError(String serverMessage) {
        if (serverMessage == null) {
            return "تعذّر الرفع السحابي";
        }
        if (serverMessage.contains("No permissions provided for action 'create'")
                || serverMessage.contains("user_unauthorized")) {
            return "فعّل صلاحية Create للمستخدمين (users) على bucket التخزين في Appwrite Console";
        }
        if (serverMessage.contains("storage_bucket_not_found")) {
            return "bucket التخزين غير موجود في Appwrite";
        }
        return serverMessage;
    }

    /** يمسح كل prefs الجلسة ويحذف ملف الصورة المحلي */
    private void clearLocalSession() {
        prefs.edit()
                .remove(KEY_SESSION)
                .remove(KEY_USER_ID)
                .remove(KEY_EMAIL)
                .remove(KEY_NAME)
                .remove(KEY_PROFILE_FILE_ID)
                .remove(KEY_PROFILE_BUCKET_ID)
                .remove(KEY_PROFILE_IMAGE_URL)
                .commit();
        File local = ProfileImageHelper.localAvatarFile(appContext);
        if (local.exists()) {
            //noinspection ResultOfMethodCallIgnored
            local.delete();
        }
    }

    private static String nullToEmpty(String s) {
        return s != null ? s : "";
    }

    /** يقرأ جسم الرد HTTP كنص */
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

    /** يستخرج message من JSON خطأ Appwrite */
    private static String parseError(String body) {
        if (body == null || body.isEmpty()) {
            return "خطأ غير معروف";
        }
        try {
            JsonObject json = JsonParser.parseString(body).getAsJsonObject();
            if (json.has("message")) {
                return json.get("message").getAsString();
            }
        } catch (Exception ignored) {
        }
        return body.length() > 120 ? body.substring(0, 120) : body;
    }
}
