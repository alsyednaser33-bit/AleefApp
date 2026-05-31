/**
 * شاشة الهوم — ترحيب بالمستخدم وإحصائيات تعلّم الحروف الـ 28.
 * إذا مسجّل دخول بيحيّيه باسمه؛ إذا لا، رسالة ضيف. كمان في زر تصفير الإحصائيات.
 */
package com.aleefapp;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.aleefapp.auth.AppwriteAuthManager;
import com.aleefapp.auth.AppwriteLetterStatsManager;
import com.aleefapp.model.LetterProgressSummary;
import com.google.android.material.button.MaterialButton;

/**
 * قطعة واجهة الهوم — تعرض الترحيب والأرقام وتسحب من السحابة لما ترجع للشاشة.
 */
public class HomeFragment extends Fragment {

    /** مدير تسجيل الدخول — عشان نعرف شو اسم المستخدم */
    private AppwriteAuthManager auth;
    /** مدير إحصائيات الحروف — محلي وسحابة */
    private AppwriteLetterStatsManager statsManager;
    /** عنوان الترحيب الكبير */
    private TextView tvHomeWelcomeTitle;
    /** سطر تحت العنوان */
    private TextView tvHomeWelcomeSubtitle;
    /** نص يشرح إن الإحصائيات للـ 28 حرف */
    private TextView tvHomeStatsSubtitle;
    /** عدد الحروف المتعلّمة */
    private TextView tvStatLearnedCount;
    /** عدد اللي قيد التعلّم */
    private TextView tvStatProgressCount;
    /** عدد اللي باقي بدون محاولات */
    private TextView tvStatRemainingCount;
    /** زر تصفير كل المحاولات */
    private MaterialButton btnResetLetterStats;

    /**
     * ينفخ layout الهوم — لسه ما ربطنا العناصر.
     */
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    /**
     * بعد ما الـ view جاهز — نربط الحقول، الهيدر، والأزرار ونحدّث الأرقام.
     */
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        auth = AppwriteAuthManager.getInstance(requireContext());
        statsManager = AppwriteLetterStatsManager.getInstance(requireContext());

        tvHomeWelcomeTitle = view.findViewById(R.id.tvHomeWelcomeTitle);
        tvHomeWelcomeSubtitle = view.findViewById(R.id.tvHomeWelcomeSubtitle);
        tvHomeStatsSubtitle = view.findViewById(R.id.tvHomeStatsSubtitle);
        tvStatLearnedCount = view.findViewById(R.id.tvStatLearnedCount);
        tvStatProgressCount = view.findViewById(R.id.tvStatProgressCount);
        tvStatRemainingCount = view.findViewById(R.id.tvStatRemainingCount);
        btnResetLetterStats = view.findViewById(R.id.btnResetLetterStats);

        UiInsets.bindScreenHeader(
                view,
                R.id.homeRoot,
                R.string.home_screen_title,
                R.string.home_screen_subtitle);

        btnResetLetterStats.setOnClickListener(v -> confirmResetStats());
        bindWelcomeMessage();
        refreshLetterStats();
    }

    /**
     * كل ما المستخدم يرجع للهوم — نحدّث الترحيب والإحصائيات عشان تكون هسه.
     */
    @Override
    public void onResume() {
        super.onResume();
        bindWelcomeMessage();
        refreshLetterStats();
    }

    /**
     * يحمّل من الذاكرة المحلية فوراً، وبعدين يطلب السحابة ويحدّث الواجهة إذا نجح.
     */
    private void refreshLetterStats() {
        statsManager.preloadLocal(ArabicLetters.ARABIC_28);
        bindLetterStats();
        statsManager.loadFromCloud(() -> {
            if (isAdded()) {
                requireActivity().runOnUiThread(this::bindLetterStats);
            }
        });
    }

    /**
     * يحسب الملخص ويحط الأرقام على النصوص — متعلّم / قيد التعلّم / متبقي.
     */
    private void bindLetterStats() {
        if (tvStatLearnedCount == null) {
            return;
        }
        LetterProgressSummary summary = statsManager.computeSummary(ArabicLetters.ARABIC_28);
        tvHomeStatsSubtitle.setText(getString(R.string.home_stats_subtitle, summary.total));
        tvStatLearnedCount.setText(String.valueOf(summary.learned));
        tvStatProgressCount.setText(String.valueOf(summary.inProgress));
        tvStatRemainingCount.setText(String.valueOf(summary.remaining));
    }

    /**
     * حوار تأكيد قبل ما نصفّر — عشان ما يضغط بالغلط.
     */
    private void confirmResetStats() {
        new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle(R.string.home_stats_reset_confirm_title)
                .setMessage(R.string.home_stats_reset_confirm_message)
                .setPositiveButton(R.string.home_stats_reset_confirm, (d, w) -> resetStats())
                .setNegativeButton(R.string.home_stats_reset_cancel, null)
                .show();
    }

    /**
     * يصفّر كل الحروف محلياً وبالسحابة ويعطي Toast لما يخلص.
     */
    private void resetStats() {
        btnResetLetterStats.setEnabled(false);
        statsManager.resetAllAttempts(ArabicLetters.ARABIC_28, () -> {
            if (!isAdded()) {
                return;
            }
            requireActivity().runOnUiThread(() -> {
                btnResetLetterStats.setEnabled(true);
                bindLetterStats();
                Toast.makeText(requireContext(), R.string.home_stats_reset_done, Toast.LENGTH_SHORT).show();
            });
        });
    }

    /**
     * يضبط رسالة الترحيب — ضيف أو مستخدم باسمه أو إيميله إذا الاسم فاضي.
     */
    private void bindWelcomeMessage() {
        if (tvHomeWelcomeTitle == null || tvHomeWelcomeSubtitle == null || auth == null) {
            return;
        }

        if (auth.isLoggedIn()) {
            String name = auth.getName();
            if (name == null || name.trim().isEmpty()) {
                name = auth.getEmail();
            }
            if (name == null || name.trim().isEmpty()) {
                tvHomeWelcomeTitle.setText(R.string.home_welcome_title_guest);
            } else {
                tvHomeWelcomeTitle.setText(getString(R.string.home_welcome_title_user, name.trim()));
            }
            tvHomeWelcomeSubtitle.setText(R.string.home_welcome_subtitle_user);
        } else {
            tvHomeWelcomeTitle.setText(R.string.home_welcome_title_guest);
            tvHomeWelcomeSubtitle.setText(R.string.home_welcome_subtitle_guest);
        }
    }
}
