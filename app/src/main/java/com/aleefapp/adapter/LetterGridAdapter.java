/**
 * محول RecyclerView لشبكة الحروف — كل صف بطاقة فيها الحرف وعداد ✓ و ✗.
 * الألوان تتغيّر حسب الأداء: أخضر إذا الصح أكثر، أحمر إذا الغلط، رمادي إذا ما جرّب.
 */
package com.aleefapp.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.aleefapp.R;
import com.aleefapp.auth.AppwriteLetterStatsManager;
import com.aleefapp.model.LetterStats;
import com.google.android.material.card.MaterialCardView;

import java.util.List;

/**
 * يربط قائمة الحروف ببطاقات الشبكة ويستمع لضغطة فتح شاشة النطق.
 */
public class LetterGridAdapter extends RecyclerView.Adapter<LetterGridAdapter.Holder> {

    /** سماكة حد البطاقة لما يكون فيها تمييز (dp) */
    private static final int STROKE_WIDTH_DP = 2;
    /** ارتفاع الظل العادي */
    private static final float ELEVATION_DEFAULT_DP = 6f;
    /** ارتفاع الظل لما البطاقة مختارة */
    private static final float ELEVATION_SELECTED_DP = 12f;

    /**
     * لما الطفل يضغط حرف — نمرّر الحرف ومكانه بالقائمة.
     */
    public interface OnLetterClickListener {
        void onLetterClick(String letter, int position);
    }

    /** قائمة الحروف الـ 28 */
    private final List<String> letters;
    /** مستمع الضغطة — عادة يفتح Activity */
    private final OnLetterClickListener listener;
    /** مصدر الإحصائيات لكل حرف */
    private final AppwriteLetterStatsManager statsManager;
    /** أي بطاقة مختارة حالياً (للتمييز البصري) */
    private int selectedPosition = RecyclerView.NO_POSITION;

    /**
     * يبني المحول بقائمة الحروف والمدير والاستماع.
     */
    public LetterGridAdapter(@NonNull List<String> letters,
                             @NonNull AppwriteLetterStatsManager statsManager,
                             OnLetterClickListener listener) {
        this.letters = letters;
        this.statsManager = statsManager;
        this.listener = listener;
    }

    /**
     * يحدّد البطاقة المختارة ويحدّث العنصر القديم والجديد فقط.
     */
    public void setSelectedPosition(int position) {
        int old = selectedPosition;
        selectedPosition = position;
        if (old != RecyclerView.NO_POSITION) {
            notifyItemChanged(old);
        }
        if (position != RecyclerView.NO_POSITION) {
            notifyItemChanged(position);
        }
    }

    /**
     * يعيد رسم كل البطاقات — لما الإحصائيات تتغيّر من السحابة.
     */
    public void refreshStats() {
        notifyDataSetChanged();
    }

    /**
     * ينفخ صف البطاقة من item_letter_grid.
     */
    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_letter_grid, parent, false);
        return new Holder(v);
    }

    /**
     * يحط الحرف والعدادات ويضبط الألوان حسب الإحصائية والاختيار.
     */
    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        String letter = letters.get(position);
        LetterStats stats = statsManager.getStats(position, letter);
        float density = holder.itemView.getResources().getDisplayMetrics().density;
        int strokePx = (int) (STROKE_WIDTH_DP * density);
        boolean isSelected = position == selectedPosition;

        holder.tv.setText(letter);
        holder.tvCorrect.setText(holder.itemView.getContext()
                .getString(R.string.letter_stat_correct, stats.correctCount));
        holder.tvWrong.setText(holder.itemView.getContext()
                .getString(R.string.letter_stat_wrong, stats.wrongCount));

        applyPerformanceStyle(holder, stats, isSelected, strokePx, density);
        applyStatTextColors(holder, stats);

        holder.card.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION || listener == null) {
                return;
            }
            listener.onLetterClick(letters.get(pos), pos);
        });
    }

    /**
     * لون الخلفية والحد والظل — حسب مختار / افتراضي / صح غالب / غلط غالب.
     */
    private void applyPerformanceStyle(Holder holder, LetterStats stats, boolean isSelected,
                                       int strokePx, float density) {
        int dominance = stats.dominance();
        int bgColor;
        int strokeColor;
        int letterColor;

        if (isSelected) {
            bgColor = R.color.letter_card_selected;
            strokeColor = R.color.white;
            letterColor = R.color.white;
            holder.card.setCardElevation(ELEVATION_SELECTED_DP * density);
            holder.card.setStrokeWidth(strokePx);
        } else if (stats.totalAttempts() == 0 || dominance == 0) {
            // لسه ما جرّب أو تعادل — بطاقة عادية
            bgColor = R.color.letter_card_default;
            strokeColor = R.color.letter_stroke;
            letterColor = R.color.text_primary;
            holder.card.setCardElevation(ELEVATION_DEFAULT_DP * density);
            holder.card.setStrokeWidth(0);
        } else if (dominance > 0) {
            bgColor = R.color.letter_card_good;
            strokeColor = R.color.letter_card_good_stroke;
            letterColor = R.color.letter_stat_correct;
            holder.card.setCardElevation(ELEVATION_DEFAULT_DP * density);
            holder.card.setStrokeWidth(strokePx);
        } else {
            bgColor = R.color.letter_card_bad;
            strokeColor = R.color.letter_card_bad_stroke;
            letterColor = R.color.letter_stat_wrong;
            holder.card.setCardElevation(ELEVATION_DEFAULT_DP * density);
            holder.card.setStrokeWidth(strokePx);
        }

        holder.card.setCardBackgroundColor(
                ContextCompat.getColor(holder.itemView.getContext(), bgColor));
        holder.card.setStrokeColor(
                ContextCompat.getColor(holder.itemView.getContext(), strokeColor));
        holder.tv.setTextColor(
                ContextCompat.getColor(holder.itemView.getContext(), letterColor));
    }

    /**
     * ألوان عداد الصح والغلط — متعادل رمادي، صح بارز أخضر، غلط بارز أحمر.
     */
    private void applyStatTextColors(Holder holder, LetterStats stats) {
        int dominance = stats.dominance();
        int correctColor;
        int wrongColor;

        if (stats.totalAttempts() == 0 || dominance == 0) {
            correctColor = R.color.letter_stat_neutral;
            wrongColor = R.color.letter_stat_neutral;
        } else if (dominance > 0) {
            correctColor = R.color.letter_stat_correct;
            wrongColor = R.color.letter_stat_muted;
        } else {
            correctColor = R.color.letter_stat_muted;
            wrongColor = R.color.letter_stat_wrong;
        }

        holder.tvCorrect.setTextColor(ContextCompat.getColor(
                holder.itemView.getContext(), correctColor));
        holder.tvWrong.setTextColor(ContextCompat.getColor(
                holder.itemView.getContext(), wrongColor));
    }

    /**
     * عدد الحروف في الشبكة.
     */
    @Override
    public int getItemCount() {
        return letters.size();
    }

    /**
     * يمسك عناصر البطاقة — كارد + حرف + عدادين.
     */
    static class Holder extends RecyclerView.ViewHolder {
        /** البطاقة الكاملة */
        final MaterialCardView card;
        /** نص الحرف الكبير */
        final TextView tv;
        /** سطر عدد الصحيح */
        final TextView tvCorrect;
        /** سطر عدد الخاطئ */
        final TextView tvWrong;

        Holder(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.letterCard);
            tv = itemView.findViewById(R.id.tvLetter);
            tvCorrect = itemView.findViewById(R.id.tvCorrectCount);
            tvWrong = itemView.findViewById(R.id.tvWrongCount);
        }
    }
}
