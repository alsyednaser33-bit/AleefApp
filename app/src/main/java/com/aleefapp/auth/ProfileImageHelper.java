/**
 * شغلة الصورة الشخصية على الجهاز — ضغط JPEG، تدوير EXIF، وحفظ بملف ثابت.
 * البروفايل والـ AuthManager بيستدعوها قبل الرفع للسحابة.
 */
package com.aleefapp.auth;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;

import androidx.exifinterface.media.ExifInterface;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * دوال ثابتة — ما في instance؛ ضغط وقراءة streams وملف avatar محلي.
 */
public final class ProfileImageHelper {

    /** أقصى حافة للصورة قبل الرفع العادي (بكسل) */
    private static final int MAX_EDGE_PX = 1024;
    /** حافة أصغر لما نضغط لـ prefs السحابة */
    private static final int CLOUD_PREF_MAX_EDGE_PX = 512;
    /** جودة JPEG الافتراضية */
    private static final int JPEG_QUALITY = 85;
    /** اسم الملف داخل filesDir */
    private static final String LOCAL_FILE = "profile_avatar.jpg";

    private ProfileImageHelper() {
    }

    /**
     * يرجّع مسار ملف الصورة المحلي.
     */
    public static File localAvatarFile(Context context) {
        return new File(context.getFilesDir(), LOCAL_FILE);
    }

    /**
     * هل في ملف صورة محفوظ ومو فاضي؟
     */
    public static boolean hasLocalAvatar(Context context) {
        File f = localAvatarFile(context);
        return f.exists() && f.length() > 0;
    }

    /**
     * يكتب بايتات JPEG على الملف المحلي — يُستخدم فور الرفع أو بعد التنزيل.
     */
    public static File saveLocalAvatar(Context context, byte[] jpegBytes) throws Exception {
        File out = localAvatarFile(context);
        try (FileOutputStream fos = new FileOutputStream(out, false)) {
            fos.write(jpegBytes);
        }
        return out;
    }

    /**
     * يفكّ الصورة، يصحّح الاتجاه، يصغّرها، ويرجّع JPEG مضغوط للرفع.
     */
    public static byte[] compressForUpload(byte[] input) throws Exception {
        if (input == null || input.length == 0) {
            throw new IllegalArgumentException("صورة فارغة");
        }
        Bitmap decoded = BitmapFactory.decodeByteArray(input, 0, input.length);
        if (decoded == null) {
            throw new IllegalArgumentException("تعذّر قراءة الصورة");
        }
        Bitmap oriented = applyExifOrientation(decoded, input);
        if (oriented != decoded) {
            decoded.recycle();
        }
        Bitmap scaled = scaleDown(oriented, MAX_EDGE_PX);
        if (scaled != oriented) {
            oriented.recycle();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out);
        scaled.recycle();
        return out.toByteArray();
    }

    /**
     * ضغط أقوى عشان base64 في prefs الحساب ما يتجاوز ~28KB على السيرفر.
     */
    public static byte[] compressForCloudPref(byte[] input, int maxBytes) throws Exception {
        byte[] base = compressForUpload(input);
        if (base.length <= maxBytes) {
            return base;
        }
        Bitmap decoded = BitmapFactory.decodeByteArray(base, 0, base.length);
        if (decoded == null) {
            throw new IllegalArgumentException("تعذّر قراءة الصورة");
        }
        byte[] best = base;
        // نجرب أحجام وجودة أقل لحد ما ندخل بالحد
        for (int edge = CLOUD_PREF_MAX_EDGE_PX; edge >= 160; edge -= 64) {
            Bitmap scaled = scaleDown(decoded, edge);
            for (int quality = 82; quality >= 40; quality -= 8) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out);
                byte[] candidate = out.toByteArray();
                if (candidate.length <= maxBytes) {
                    if (scaled != decoded) {
                        scaled.recycle();
                    }
                    decoded.recycle();
                    return candidate;
                }
                if (candidate.length < best.length) {
                    best = candidate;
                }
            }
            if (scaled != decoded) {
                scaled.recycle();
            }
        }
        decoded.recycle();
        return best;
    }

    /**
     * يصغّر الصورة إذا أي حافة أكبر من maxEdge — يحافظ على النسبة.
     */
    private static Bitmap scaleDown(Bitmap source, int maxEdge) {
        int w = source.getWidth();
        int h = source.getHeight();
        if (w <= maxEdge && h <= maxEdge) {
            return source;
        }
        float scale = Math.min((float) maxEdge / w, (float) maxEdge / h);
        int nw = Math.max(1, Math.round(w * scale));
        int nh = Math.max(1, Math.round(h * scale));
        return Bitmap.createScaledBitmap(source, nw, nh, true);
    }

    /**
     * يقرأ EXIF ويلفّ الصورة إذا الكاميرا صوّرتها مقلوبة.
     */
    private static Bitmap applyExifOrientation(Bitmap bitmap, byte[] data) {
        try {
            ExifInterface exif = new ExifInterface(new ByteArrayInputStream(data));
            int orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            Matrix matrix = new Matrix();
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90:
                    matrix.postRotate(90f);
                    break;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    matrix.postRotate(180f);
                    break;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    matrix.postRotate(270f);
                    break;
                case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                    matrix.postScale(-1f, 1f);
                    break;
                default:
                    return bitmap;
            }
            Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            return rotated != null ? rotated : bitmap;
        } catch (Exception e) {
            return bitmap;
        }
    }

    /**
     * يقرأ InputStream كامل لمصفوفة بايت — من المعرض أو الكاميرا.
     */
    public static byte[] readStream(InputStream in) throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int n;
        while ((n = in.read(chunk)) != -1) {
            buffer.write(chunk, 0, n);
        }
        return buffer.toByteArray();
    }
}
