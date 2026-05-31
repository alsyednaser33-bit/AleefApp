/**
 * هاي الشاشة الرئيسية للتطبيق — يعني أول ما يفتح المستخدم بيشوفها.
 * فيها شريط تنقل سفلي (هوم، حروف، بروفايل) وبتبدّل بين الـ Fragments حسب ما يختار.
 * كمان هسه بتجهّز قواعد Appwrite (profiles و letter_stats) عشان البيانات تكون جاهزة.
 */
package com.aleefapp;

import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.Fragment;

import com.aleefapp.auth.AppwriteLetterStatsSetup;
import com.aleefapp.auth.AppwriteProfilesSetup;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * النشاط الرئيسي — يمسك الـ Activity كامل ويوجّه التنقل بين تبويبات التطبيق.
 */
public class MainActivity extends AppCompatActivity {

    /** مفتاح حفظ أي تبويب كان مختار قبل ما التطبيق ينقفل (عشان يرجع نفسه) */
    private static final String KEY_SELECTED_NAV = "selected_nav";

    /** شريط التنقل السفلي — هوم / حروف / بروفايل */
    private BottomNavigationView bottomNavigation;
    /** رقم التبويب المختار حالياً (مثلاً nav_home) */
    private int selectedNavId = R.id.nav_home;

    /**
     * أول ما الشاشة تتفتح — نركّب الـ layout، الـ RTL، الـ insets، ونربط التنقل.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // خلّينا المحتوى يطلع تحت شريط الحالة (مش وراه)
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(Color.TRANSPARENT);
        }
        // أيقونات شريط الحالة غامقة عشان تبان على الخلفية الفاتحة
        WindowInsetsControllerCompat controller =
                new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(true);

        setContentView(R.layout.activity_main);
        // اتجاه من اليمين لليسار — منيح للعربي
        ViewCompat.setLayoutDirection(findViewById(R.id.mainRoot), ViewCompat.LAYOUT_DIRECTION_RTL);

        bottomNavigation = findViewById(R.id.bottomNavigation);
        applyInsets();
        // عشان مجموعات السحابة تكون موجودة — نطلّعها بخيط منفصل
        AppwriteProfilesSetup.ensureProfilesCollectionAsync();
        AppwriteLetterStatsSetup.ensureCollectionAsync();

        // إذا رجعنا من دوران الشاشة، نرجّع التبويب اللي كان مختار
        if (savedInstanceState != null) {
            selectedNavId = savedInstanceState.getInt(KEY_SELECTED_NAV, R.id.nav_home);
        }

        // أول فتح فقط — نعرض الهوم؛ إذا في saved state التبويب يتضبط بعدين
        if (savedInstanceState == null) {
            showFragment(new HomeFragment());
        }

        // لما المستخدم يضغط تبويب — نبدّل الـ Fragment
        bottomNavigation.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_home) {
                showFragment(new HomeFragment());
                selectedNavId = id;
                return true;
            }
            if (id == R.id.nav_letters) {
                showFragment(new LettersFragment());
                selectedNavId = id;
                return true;
            }
            if (id == R.id.nav_profile) {
                showFragment(new ProfileFragment());
                selectedNavId = id;
                return true;
            }
            return false;
        });
        bottomNavigation.setSelectedItemId(selectedNavId);
    }

    /**
     * نحفظ التبويب المختار عشان ما يضيع لو النظام قتل الـ Activity.
     */
    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_SELECTED_NAV, selectedNavId);
    }

    /**
     * يستبدل الـ Fragment اللي في الـ host بالقطعة الجديدة.
     */
    private void showFragment(Fragment fragment) {
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.navHostFragment, fragment)
                .commit();
    }

    /**
     * يضبط padding للشريط السفلي عشان ما يدخل تحت أزرار النظام.
     */
    private void applyInsets() {
        View root = findViewById(R.id.mainRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars()
                            | WindowInsetsCompat.Type.displayCutout());
            bottomNavigation.setPadding(0, 0, 0, bars.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
    }
}
