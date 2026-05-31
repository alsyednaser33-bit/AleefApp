/**
 * شاشة شبكة الحروف الـ 28 — كل حرف بطاقة فيها عداد صح/غلط.
 * لما يضغط حرف بيفتح شاشة النطق (PronunciationActivity).
 */
package com.aleefapp;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.aleefapp.adapter.LetterGridAdapter;
import com.aleefapp.auth.AppwriteLetterStatsManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * قطعة واجهة الحروف — RecyclerView بأربع أعمدة وتحديث إحصائيات من السحابة.
 */
public class LettersFragment extends Fragment {

    /** مدير إحصائيات الاستماع لكل حرف */
    private AppwriteLetterStatsManager statsManager;
    /** محول الشبكة — يربط الحروف بالبطاقات */
    private LetterGridAdapter adapter;
    /** قائمة الـ 28 حرف — ثابتة من ArabicLetters */
    private final List<String> letters = new ArrayList<>(Arrays.asList(ArabicLetters.ARABIC_28));

    /**
     * ينفخ layout شبكة الحروف.
     */
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_letters, container, false);
    }

    /**
     * يركّب الهيدر، الشبكة 4×7، والضغطة اللي تفتح النطق.
     */
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        UiInsets.bindScreenHeader(
                view,
                R.id.lettersRoot,
                R.string.letters_screen_title,
                R.string.letters_screen_subtitle);

        statsManager = AppwriteLetterStatsManager.getInstance(requireContext());
        statsManager.preloadLocal(letters.toArray(new String[0]));

        RecyclerView recycler = view.findViewById(R.id.recyclerLettersGrid);
        recycler.setLayoutManager(new GridLayoutManager(requireContext(), 4));
        adapter = new LetterGridAdapter(letters, statsManager, (letter, position) -> {
            // نمرّر الحرف والموقع عشان الإحصائية تتسجّل على الفهرس الصح
            Intent intent = new Intent(requireContext(), PronunciationActivity.class);
            intent.putExtra(PronunciationActivity.EXTRA_LETTER, letter);
            intent.putExtra(PronunciationActivity.EXTRA_POSITION, position);
            startActivity(intent);
        });
        recycler.setAdapter(adapter);
    }

    /**
     * لما يرجع من شاشة النطق — نحدّث الألوان والعدادات من المحلي والسحابة.
     */
    @Override
    public void onResume() {
        super.onResume();
        if (statsManager == null || adapter == null || !isAdded()) {
            return;
        }
        statsManager.preloadLocal(letters.toArray(new String[0]));
        adapter.refreshStats();
        statsManager.loadFromCloud(() -> {
            if (isAdded() && adapter != null) {
                requireActivity().runOnUiThread(adapter::refreshStats);
            }
        });
    }
}
