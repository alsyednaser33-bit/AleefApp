/**
 * ثوابت الحروف العربية الـ 28 وأسماءها المنطوقة.
 * هون كمان منطق مطابقة النطق: شو سمعنا من الميكروفون يطابق الحرف المتوقع ولا لا.
 * التعرّف الصوتي أحياناً يكتب حروف غلط — هاي الشغلة تسامح وتقارن بذكاء.
 */
package com.aleefapp;

/**
 * كلاس نهائي — مصفوفات ثابتة ودوال مطابقة؛ ما ننشئ منه objects.
 */
public final class ArabicLetters {

    /** الحروف بالترتيب التعليمي — 28 حرف */
    public static final String[] ARABIC_28 = {
            "أ", "ب", "ت", "ث", "ج", "ح", "خ", "د", "ذ", "ر", "ز", "س", "ش", "ص", "ض",
            "ط", "ظ", "ع", "غ", "ف", "ق", "ك", "ل", "م", "ن", "ه", "و", "ي"
    };

    /** أسماء الحروف للنطق (ألف، باء، ...) — للـ TTS والمقارنة */
    public static final String[] ARABIC_LETTER_NAMES = {
            "ألف", "باء", "تاء", "ثاء", "جيم", "حاء", "خاء", "دال", "ذال", "راء", "زاي",
            "سين", "شين", "صاد", "ضاد", "طاء", "ظاء", "عين", "غين", "فاء", "قاف", "كاف",
            "لام", "ميم", "نون", "هاء", "واو", "ياء"
    };

    /**
     * بدائل نطق إضافية لكل حرف — كلمات ممكن يفهمها محرك Google غلط عن الاسم الرسمي.
     */
    private static final String[][] SPEECH_EXTRAS = {
            new String[] {"ايف", "ايلف", "ليف"},
            new String[] {"با", "ب"},
            new String[] {"تا", "ت"},
            new String[] {"ثا", "ث"},
            new String[] {"جا", "ج"},
            new String[] {"حا", "ح"},
            new String[] {"خا", "خ"},
            new String[] {"دا", "د"},
            new String[] {"ذا", "ذ"},
            new String[] {"را", "ري"},
            new String[0],
            new String[] {"سي"},
            new String[] {"\u0634"},
            new String[] {"ساد"},
            new String[0],
            new String[] {"\u0637"},
            new String[] {"\u0638"},
            new String[0],
            new String[0],
            new String[0],
            new String[0],
            new String[0],
            new String[0],
            new String[0],
            new String[0],
            new String[0],
            new String[0]
    };

    private ArabicLetters() {
    }

    /**
     * يرجّع اسم الحرف المنطوق (مثل «ألف») — إذا مش معروف يرجّع نفس الحرف.
     */
    public static String spokenLetterName(String letter) {
        if (letter == null || letter.isEmpty()) {
            return "";
        }
        for (int i = 0; i < ARABIC_28.length; i++) {
            if (ARABIC_28[i].equals(letter)) {
                return ARABIC_LETTER_NAMES[i];
            }
        }
        return letter;
    }

    /**
     * هل النص اللي سمعناه (قد يكون عدة نتائج مفصولة بـ |) يطابق الحرف أو اسمه؟
     */
    public static boolean heardMatchesExpected(String rawCombined, String glyph, String spokenName) {
        if (rawCombined == null || rawCombined.trim().isEmpty()) {
            return false;
        }
        // نجرّب كل فرضية لوحدها
        String[] parts = rawCombined.split("[|]");
        for (String p : parts) {
            if (hypothesisMatchesLetter(p.trim(), glyph, spokenName)) {
                return true;
            }
        }
        return hypothesisMatchesLetter(
                rawCombined.replaceAll("\\s*\\|\\s*", " ").trim(), glyph, spokenName);
    }

    /**
     * تطبيع عربي فضفاض — يشيل التشكيل ويوحّد ألف وياء وكاف وغيرها.
     */
    private static String normalizeArabicLoose(String s) {
        if (s == null) {
            return "";
        }
        String t = s.trim().replace('\u0640', ' ');
        t = t.replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا');
        t = t.replace('ٱ', 'ا').replace('ى', 'ي');
        t = t.replace('\u06CC', 'ي').replace('\u06D2', 'ي');
        t = t.replace('\u06A9', 'ك');
        t = t.replace('پ', 'ب');
        t = t.replace('چ', 'ج');
        t = t.replace('ژ', 'ز');
        t = t.replace('گ', 'ك');
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c < '\u064B' || c > '\u065F') {
                sb.append(c);
            }
        }
        return sb.toString().replaceAll("\\s+", "");
    }

    /**
     * رقم الحرف في مصفوفة ARABIC_28 — -1 إذا مش موجود.
     */
    private static int letterIndexForGlyph(String glyph) {
        if (glyph == null) {
            return -1;
        }
        for (int i = 0; i < ARABIC_28.length; i++) {
            if (ARABIC_28[i].equals(glyph)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * مسافة تحرير بين نصين — عشان نسمح بغلطة حرف أو اتنين بالنطق.
     */
    private static int levenshtein(String a, String b) {
        int n = a.length();
        int m = b.length();
        if (n == 0) {
            return m;
        }
        if (m == 0) {
            return n;
        }
        int[] prev = new int[m + 1];
        for (int j = 0; j <= m; j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= n; i++) {
            int[] cur = new int[m + 1];
            cur[0] = i;
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= m; j++) {
                int ins = cur[j - 1] + 1;
                int del = prev[j] + 1;
                int sub = prev[j - 1] + (ca == b.charAt(j - 1) ? 0 : 1);
                cur[j] = Math.min(ins, Math.min(del, sub));
            }
            prev = cur;
        }
        return prev[m];
    }

    /**
     * يشيل كلمات زائدة الطفل ممكن يقولها («حرف»، «يقول»...).
     */
    private static String lightStripUtterance(String raw) {
        if (raw == null) {
            return "";
        }
        return raw
                .replace("حرف", " ")
                .replace("الحرف", " ")
                .replace("ايقول", " ")
                .replace("يقول", " ");
    }

    /**
     * هل النص المسموع قريب من اسم الحرف بعد التطبيع؟
     */
    private static boolean similarSpokenName(String h, String sn) {
        if (sn.isEmpty() || h.isEmpty()) {
            return false;
        }
        if (h.length() > 16) {
            return false;
        }
        int d = levenshtein(h, sn);
        if (d == 0 || d == 1) {
            return true;
        }
        int n = sn.length();
        if (d == 2 && n >= 3) {
            return true;
        }
        return d == 2 && h.length() <= 7 && n >= 2 && Math.abs(h.length() - n) <= 2;
    }

    /**
     * يفحص فرضية واحدة: يحتوي الاسم، أو بديل SPEECH_EXTRAS، أو الحرف نفسه، أو تشابه اسم.
     */
    private static boolean hypothesisMatchesLetter(String hypothesis, String glyph, String spokenName) {
        if (hypothesis == null) {
            return false;
        }
        String h = normalizeArabicLoose(lightStripUtterance(hypothesis));
        if (h.isEmpty()) {
            return false;
        }
        String sn = normalizeArabicLoose(spokenName);
        if (!sn.isEmpty() && h.contains(sn)) {
            return true;
        }
        int idx = letterIndexForGlyph(glyph);
        if (idx >= 0 && idx < SPEECH_EXTRAS.length) {
            for (String e : SPEECH_EXTRAS[idx]) {
                if (e == null) {
                    continue;
                }
                String ex = normalizeArabicLoose(e);
                if (ex.isEmpty()) {
                    continue;
                }
                if (ex.length() == 1) {
                    char c = ex.charAt(0);
                    if (h.length() == 1) {
                        return h.charAt(0) == c;
                    }
                    if (h.length() == 2) {
                        return h.charAt(0) == c;
                    }
                    continue;
                }
                if (h.contains(ex)) {
                    return true;
                }
            }
        }
        if (!sn.isEmpty() && similarSpokenName(h, sn)) {
            return true;
        }
        String g = normalizeArabicLoose(glyph);
        if (g.length() == 1) {
            if (h.length() == 1) {
                return h.equals(g);
            }
            if (h.length() == 2) {
                return h.equals(g) || h.indexOf(g) == 0;
            }
        }
        return false;
    }
}
