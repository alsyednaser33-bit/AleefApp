/**
 * شغلة مساعدة للواجهة — تضبط الهيدر تحت شريط الحالة والـ notch.
 * أي شاشة فيها عنوان علوي تقدر تستدعي هاي الدوال عشان ما يتغطى النص.
 */
package com.aleefapp;

import android.view.View;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * كلاس ثابت — ما نعمل منه instances؛ بس دوال padding للهيدر.
 */
public final class UiInsets {

    /** منع إنشاء كائن — هاي شغلة utilities بس */
    private UiInsets() {
    }

    /**
     * padding علوي للهيدر تحت شريط الحالة والـ notch — عشان العنوان يبان منيح.
     */
    public static void applyHeaderSafeArea(View headerInner, View insetRoot) {
        if (headerInner == null || insetRoot == null) {
            return;
        }
        float density = insetRoot.getResources().getDisplayMetrics().density;
        int padH = (int) (20 * density);
        int padBottom = (int) (16 * density);

        ViewCompat.setOnApplyWindowInsetsListener(insetRoot, (v, insets) -> {
            // ناخذ أكبر قيمة بين status bar و cutout — يعني الأمان من الجهتين
            Insets status = insets.getInsets(WindowInsetsCompat.Type.statusBars());
            Insets cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout());
            int top = Math.max(status.top, cutout.top);
            headerInner.setPadding(padH, top + padBottom, padH, padBottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(insetRoot);
    }

    /**
     * يربط عنوان ووصف الهيدر من strings ويطبّق safe area على نفس الجذر.
     */
    public static void bindScreenHeader(View view, int rootId, int titleRes, int subtitleRes) {
        android.widget.TextView tvTitle = view.findViewById(R.id.tvHeaderTitle);
        android.widget.TextView tvSubtitle = view.findViewById(R.id.tvHeaderSubtitle);
        if (tvTitle != null) {
            tvTitle.setText(titleRes);
        }
        if (tvSubtitle != null) {
            tvSubtitle.setText(subtitleRes);
        }
        applyHeaderSafeArea(view.findViewById(R.id.headerInner), view.findViewById(rootId));
    }
}
