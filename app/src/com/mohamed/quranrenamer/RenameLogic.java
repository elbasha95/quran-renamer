package com.mohamed.quranrenamer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * منطق إعادة التسمية النقي (بدون أي اعتماد على أندرويد) حتى يُختبر على JVM:
 * استخراج رقم السورة من اسم الملف، صيغ الاسم الجديد، وتخطيط آمن
 * لا يكتب فوق ملف موجود أبدًا.
 */
public final class RenameLogic {
    private RenameLogic() {}

    /** صيغ الاسم الجديد. */
    public static final int FORMAT_NUM_NAME = 0; // 001 - الفاتحة (الافتراضي، يحفظ الترتيب)
    public static final int FORMAT_NAME_ONLY = 1; // الفاتحة
    public static final int FORMAT_NAME_NUM = 2; // الفاتحة - 001

    /** حالة كل ملف في خطة التسمية. */
    public static final int STATUS_READY = 0;   // سيُعاد تسميته
    public static final int STATUS_ALREADY = 1; // اسمه صحيح بالفعل
    public static final int STATUS_UNKNOWN = 2; // لا رقم سورة واضحًا: لا يُلمس

    public static final class PlanItem {
        public final String oldName;
        public final String newName; // null عند STATUS_UNKNOWN
        public final int surah;      // 1..114 أو -1
        public final int status;

        PlanItem(String oldName, String newName, int surah, int status) {
            this.oldName = oldName;
            this.newName = newName;
            this.surah = surah;
            this.status = status;
        }
    }

    /** تحويل الأرقام العربية (٠١٢٣) والفارسية (۰۱۲۳) إلى أرقام لاتينية. */
    public static String normalizeDigits(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '٠' && c <= '٩') out.append((char) ('0' + (c - '٠')));
            else if (c >= '۰' && c <= '۹') out.append((char) ('0' + (c - '۰')));
            else out.append(c);
        }
        return out.toString();
    }

    /**
     * فصل الامتداد عن اسم الملف: يعيد {الأساس، الامتداد مع النقطة أو ""}.
     * الامتداد يُقبل فقط إن كان 1..5 أحرف/أرقام بعد آخر نقطة، واسم الملف
     * لا يبدأ بنقطة (ملفات مخفية مثل .nomedia بلا امتداد).
     */
    public static String[] splitExtension(String fileName) {
        if (fileName == null) return new String[]{"", ""};
        int dot = fileName.lastIndexOf('.');
        if (dot <= 0 || dot == fileName.length() - 1) return new String[]{fileName, ""};
        String ext = fileName.substring(dot + 1);
        if (ext.length() > 5) return new String[]{fileName, ""};
        for (int i = 0; i < ext.length(); i++) {
            char c = ext.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9');
            if (!ok) return new String[]{fileName, ""};
        }
        return new String[]{fileName.substring(0, dot), fileName.substring(dot)};
    }

    /**
     * استخراج رقم السورة 1..114 من اسم الملف، أو -1 إن لم يوجد رقم واضح.
     * أمثلة مقبولة: 1، 01، 001، 1.jpg، surah-1، سورة ١١٤، 001 - الفاتحة.
     * قواعد الأمان:
     * - تُفحص مجموعات الأرقام في أساس الاسم (دون الامتداد).
     * - المجموعات خارج 1..114 تُتجاهل (مثل سنة 2024).
     * - إن بقيت قيمة واحدة مميزة فهي رقم السورة (تكرار نفس الرقم مقبول).
     * - إن وُجدت قيمتان مختلفتان داخل النطاق فالاسم غامض ويُترك دون لمس.
     */
    public static int extractSurahNumber(String fileName) {
        if (fileName == null) return -1;
        String base = normalizeDigits(splitExtension(fileName.trim())[0]);
        // لاحقة نسخة مكررة في النهاية مثل "112 (1)" أو "36 - Copy" ليست رقم سورة:
        // تُحذف إن بقي رقم آخر قبلها، فيبقى رقم السورة وحده واضحًا.
        String stripped = base.replaceAll("\\s*\\(\\d{1,2}\\)\\s*$", "")
                .replaceAll("(?i)\\s*-\\s*(copy|نسخة)\\s*$", "");
        if (!stripped.equals(base) && stripped.matches(".*\\d.*")) base = stripped;
        Set<Integer> candidates = new HashSet<Integer>();
        int i = 0;
        while (i < base.length()) {
            char c = base.charAt(i);
            if (c >= '0' && c <= '9') {
                int j = i;
                while (j < base.length() && base.charAt(j) >= '0' && base.charAt(j) <= '9') j++;
                String group = base.substring(i, j);
                // مجموعات طويلة جدًا (أرقام هواتف/طوابع زمنية) ليست رقم سورة
                if (group.length() <= 3) {
                    int value = Integer.parseInt(group);
                    if (value >= 1 && value <= 114) candidates.add(value);
                }
                i = j;
            } else {
                i++;
            }
        }
        if (candidates.size() == 1) return candidates.iterator().next();
        return -1;
    }

    /** الرقم بثلاث خانات: 1 ← 001، 36 ← 036، 114 ← 114. */
    public static String padded(int number) {
        if (number < 10) return "00" + number;
        if (number < 100) return "0" + number;
        return String.valueOf(number);
    }

    /** أساس الاسم الجديد دون امتداد، حسب الصيغة المختارة. */
    public static String formatBase(int surah, int format) {
        String name = Surahs.name(surah);
        if (name == null) return null;
        switch (format) {
            case FORMAT_NAME_ONLY:
                return name;
            case FORMAT_NAME_NUM:
                return name + " - " + padded(surah);
            case FORMAT_NUM_NAME:
            default:
                return padded(surah) + " - " + name;
        }
    }

    /** الاسم الجديد الكامل مع الحفاظ على الامتداد الأصلي، أو null إن كان مجهولًا. */
    public static String targetName(String fileName, int format) {
        int surah = extractSurahNumber(fileName);
        if (surah < 0) return null;
        String ext = splitExtension(fileName.trim())[1];
        return formatBase(surah, format) + ext;
    }

    /**
     * تخطيط إعادة تسمية قائمة أسماء ملفات موجودة في مجلد واحد.
     * - الترتيب: برقم السورة ثم الاسم، وغير المعروفة أخيرًا أبجديًا.
     * - لا كتابة فوق موجود: عند تعارض الهدف يُضاف (2)، (3)... حتى اسم حر.
     * - الاسم الصحيح بالفعل يُترك ويُحسب STATUS_ALREADY.
     * المعاينة والتنفيذ يستخدمان الخطة نفسها فتتطابق النتيجة مع ما رآه المستخدم.
     */
    public static List<PlanItem> plan(List<String> fileNames, final int format) {
        List<String> sorted = new ArrayList<String>();
        if (fileNames != null) {
            for (String n : fileNames) if (n != null && n.trim().length() > 0) sorted.add(n);
        }
        Collections.sort(sorted, new Comparator<String>() {
            @Override public int compare(String a, String b) {
                int na = extractSurahNumber(a);
                int nb = extractSurahNumber(b);
                if (na >= 0 && nb >= 0 && na != nb) return na - nb;
                if (na >= 0 && nb < 0) return -1;
                if (na < 0 && nb >= 0) return 1;
                return a.compareToIgnoreCase(b);
            }
        });

        Set<String> present = new HashSet<String>(sorted);
        List<PlanItem> out = new ArrayList<PlanItem>();
        for (String oldName : sorted) {
            int surah = extractSurahNumber(oldName);
            if (surah < 0) {
                out.add(new PlanItem(oldName, null, -1, STATUS_UNKNOWN));
                continue;
            }
            String ext = splitExtension(oldName.trim())[1];
            String base = formatBase(surah, format);
            String target = base + ext;
            if (target.equals(oldName)) {
                out.add(new PlanItem(oldName, target, surah, STATUS_ALREADY));
                continue;
            }
            if (present.contains(target)) {
                String candidate = null;
                for (int k = 2; k <= 99; k++) {
                    String c = base + " (" + k + ")" + ext;
                    if (!present.contains(c)) { candidate = c; break; }
                }
                if (candidate == null) {
                    // تعارض لا يُحل: اترك الملف دون لمس واعرضه كغير معروف السبب
                    out.add(new PlanItem(oldName, null, surah, STATUS_UNKNOWN));
                    continue;
                }
                target = candidate;
            }
            present.remove(oldName);
            present.add(target);
            out.add(new PlanItem(oldName, target, surah, STATUS_READY));
        }
        return out;
    }
}
