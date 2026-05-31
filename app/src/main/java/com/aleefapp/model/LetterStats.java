/**
 * إحصائية حرف واحد — كم مرة نطق صح وكم مرة غلط.
 * الشبكة والسحابة بتحفظ نفس الشكل عشان الألوان تتغيّر على البطاقة.
 */
package com.aleefapp.model;

import androidx.annotation.NonNull;

/**
 * نموذج بيانات لحرف معيّن وفهرسه وعدادات المحاولات.
 */
public class LetterStats {

    /** الحرف نفسه (مثل أ، ب) */
    public final String letter;
    /** رقمه بين الـ 28 (من 0 لـ 27) */
    public final int letterIndex;
    /** عدد المحاولات اللي سُمع فيها نطق صحيح */
    public int correctCount;
    /** عدد المحاولات اللي سُمع فيها غلط أو ما سُمع شي */
    public int wrongCount;

    /**
     * يبدأ العدادات من صفر — لما ما في بيانات محفوظة بعد.
     */
    public LetterStats(@NonNull String letter, int letterIndex) {
        this.letter = letter;
        this.letterIndex = letterIndex;
    }

    /**
     * يحمّل أعداد جاهزة من التخزين المحلي أو السحابة.
     */
    public LetterStats(@NonNull String letter, int letterIndex, int correctCount, int wrongCount) {
        this.letter = letter;
        this.letterIndex = letterIndex;
        this.correctCount = correctCount;
        this.wrongCount = wrongCount;
    }

    /**
     * مجموع كل المحاولات — صح + غلط.
     */
    public int totalAttempts() {
        return correctCount + wrongCount;
    }

    /**
     * شو اللي غالب على الحرف: 0 متعادل، 1 صح أكثر، -1 غلط أكثر — عشان لون البطاقة.
     */
    public int dominance() {
        if (correctCount > wrongCount) {
            return 1;
        }
        if (wrongCount > correctCount) {
            return -1;
        }
        return 0;
    }
}
