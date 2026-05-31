/**
 * شاشة تمرين نطق حرف واحد — جت من شبكة الحروف بالـ Intent.
 * فيها شريط رجوع، عرض الحرف، وبطاقتين: استماع نموذج وفحص نطق الطفل.
 */
package com.aleefapp;

import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.card.MaterialCardView;

/**
 * نشاط النطق — يجهّز الواجهة ويسلّم الشغل الثقيل لـ PronunciationController.
 */
public class PronunciationActivity extends AppCompatActivity {

    /** مفتاح Intent: الحرف المختار */
    public static final String EXTRA_LETTER = "extra_letter";
    /** مفتاح Intent: رقم الحرف في القائمة (للإحصائيات) */
    public static final String EXTRA_POSITION = "extra_position";

    /** المتحكّم بالنطق والاستماع والـ TTS */
    private PronunciationController pronunciationController;

    /**
     * يفتح الشاشة — إذا ما في حرف يقفل؛ وإلا يربط الـ controller.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(Color.TRANSPARENT);
        }
        WindowInsetsControllerCompat c = new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        c.setAppearanceLightStatusBars(true);
        setContentView(R.layout.activity_pronunciation);
        ViewCompat.setLayoutDirection(findViewById(R.id.pronunciationRoot), ViewCompat.LAYOUT_DIRECTION_RTL);

        String letter = getIntent().getStringExtra(EXTRA_LETTER);
        // بدون حرف ما في شغلة — نرجع للخلف
        if (letter == null || letter.isEmpty()) {
            finish();
            return;
        }

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        toolbar.setTitle(getString(R.string.pronunciation_screen_title_letter, letter));

        TextView tvSelectedLetter = findViewById(R.id.tvSelectedLetter);
        TextView tvLetterName = findViewById(R.id.tvLetterName);
        tvSelectedLetter.setText(letter);
        tvLetterName.setText(ArabicLetters.spokenLetterName(letter));

        MaterialCardView cardPronunciation = findViewById(R.id.cardPronunciation);
        MaterialCardView cardPronunciationTest = findViewById(R.id.cardPronunciationTest);
        TextView tvPronunciationHint = findViewById(R.id.tvPronunciationHint);
        TextView tvPronunciationTestResult = findViewById(R.id.tvPronunciationTestResult);

        View headerInner = findViewById(R.id.toolbar);
        UiInsets.applyHeaderSafeArea(headerInner, findViewById(R.id.pronunciationRoot));

        pronunciationController = new PronunciationController(this);
        pronunciationController.bindViews(
                cardPronunciation, cardPronunciationTest, tvPronunciationHint, tvPronunciationTestResult);
        pronunciationController.selectLetter(letter, getIntent().getIntExtra(EXTRA_POSITION, -1));
    }

    /**
     * يمرّر نتيجة إذن الميكروفون للـ controller.
     */
    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (pronunciationController != null) {
            pronunciationController.onRequestPermissionsResult(requestCode, grantResults);
        }
    }

    /**
     * لازم نوقف TTS والتعرّف عشان ما يضل شغّال بالخلفية.
     */
    @Override
    protected void onDestroy() {
        if (pronunciationController != null) {
            pronunciationController.release();
            pronunciationController = null;
        }
        super.onDestroy();
    }
}
