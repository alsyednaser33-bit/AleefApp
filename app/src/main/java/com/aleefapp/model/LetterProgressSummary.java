/**
 * ملخص أرقام التقدّم على الـ 28 حرف — كم متعلّم، كم لسه، كم قيد المحاولة.
 * الهوم بيستخدم هاي الأرقام عشان يعرض البطاقات الإحصائية.
 */
package com.aleefapp.model;

/**
 * كائن بسيط يحمل أربع أعداد جاهزة للعرض — ما فيه منطق، بس بيانات.
 */
public class LetterProgressSummary {

    /** حروف اللي الصح فيها أكثر من الغلط — يعتبرها متعلّمة */
    public final int learned;
    /** حروف فيها محاولات بس لسه ما تفوّق الصح */
    public final int inProgress;
    /** حروف ما جرّبها المستخدم ولا مرة */
    public final int remaining;
    /** المجموع الكلي (عادة 28) */
    public final int total;

    /**
     * يبني الملخص من الأرقام المحسوبة — الهوم والـ stats manager بيمرّروها.
     */
    public LetterProgressSummary(int learned, int inProgress, int remaining, int total) {
        this.learned = learned;
        this.inProgress = inProgress;
        this.remaining = remaining;
        this.total = total;
    }
}
