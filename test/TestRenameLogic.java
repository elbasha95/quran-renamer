import com.mohamed.quranrenamer.RenameLogic;
import com.mohamed.quranrenamer.Surahs;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

/** اختبارات منطقية على JVM لمنطق التسمية (تشغّل من build.sh أو يدويًا). */
public class TestRenameLogic {
    private static int passed = 0;

    private static void check(boolean cond, String label) {
        if (!cond) throw new AssertionError("فشل: " + label);
        passed++;
    }

    private static void eq(Object actual, Object expected, String label) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("فشل: " + label + " — المتوقع <" + expected
                    + "> والفعلي <" + actual + ">");
        }
        passed++;
    }

    public static void main(String[] args) {
        // --- قائمة السور ---
        eq(Surahs.NAMES.length, 114, "عدد السور 114");
        eq(new HashSet<String>(Arrays.asList(Surahs.NAMES)).size(), 114, "لا تكرار في الأسماء");
        eq(Surahs.name(1), "الفاتحة", "سورة 1");
        eq(Surahs.name(2), "البقرة", "سورة 2");
        eq(Surahs.name(3), "آل عمران", "سورة 3");
        eq(Surahs.name(9), "التوبة", "سورة 9");
        eq(Surahs.name(18), "الكهف", "سورة 18");
        eq(Surahs.name(36), "يس", "سورة 36");
        eq(Surahs.name(55), "الرحمن", "سورة 55");
        eq(Surahs.name(67), "الملك", "سورة 67");
        eq(Surahs.name(112), "الإخلاص", "سورة 112");
        eq(Surahs.name(114), "الناس", "سورة 114");
        eq(Surahs.name(0), null, "رقم 0 غير صالح");
        eq(Surahs.name(115), null, "رقم 115 غير صالح");
        for (String n : Surahs.NAMES) check(n != null && n.trim().length() > 0, "اسم غير فارغ");

        // --- استخراج الرقم ---
        eq(RenameLogic.extractSurahNumber("1"), 1, "1");
        eq(RenameLogic.extractSurahNumber("01"), 1, "01");
        eq(RenameLogic.extractSurahNumber("001"), 1, "001");
        eq(RenameLogic.extractSurahNumber("1.jpg"), 1, "1.jpg");
        eq(RenameLogic.extractSurahNumber("114.png"), 114, "114.png");
        eq(RenameLogic.extractSurahNumber("surah-1.mp3"), 1, "surah-1");
        eq(RenameLogic.extractSurahNumber("surah_036.mp3"), 36, "surah_036");
        eq(RenameLogic.extractSurahNumber("سورة 18.pdf"), 18, "سورة 18");
        eq(RenameLogic.extractSurahNumber("١١٤.jpg"), 114, "أرقام عربية ١١٤");
        eq(RenameLogic.extractSurahNumber("٠٣٦.mp3"), 36, "أرقام عربية ٠٣٦");
        eq(RenameLogic.extractSurahNumber("001 - الفاتحة.jpg"), 1, "اسم صحيح بالفعل");
        eq(RenameLogic.extractSurahNumber("2024-001.jpg"), 1, "سنة + رقم");
        eq(RenameLogic.extractSurahNumber("1 (1).jpg"), 1, "نسخة مكررة نفس الرقم");
        eq(RenameLogic.extractSurahNumber("112 (1).mp3"), 112, "نسخة مكررة لسورة 112");
        eq(RenameLogic.extractSurahNumber("36 - Copy.mp3"), 36, "لاحقة Copy");
        eq(RenameLogic.extractSurahNumber("0.jpg"), -1, "صفر مرفوض");
        eq(RenameLogic.extractSurahNumber("115.jpg"), -1, "115 مرفوض");
        eq(RenameLogic.extractSurahNumber("photo.jpg"), -1, "بلا رقم");
        eq(RenameLogic.extractSurahNumber(".nomedia"), -1, "ملف مخفي");
        eq(RenameLogic.extractSurahNumber("IMG_20240101.jpg"), -1, "طابع زمني طويل");
        eq(RenameLogic.extractSurahNumber("2-3.jpg"), -1, "رقمان مختلفان: غامض");
        eq(RenameLogic.extractSurahNumber(null), -1, "null");
        eq(RenameLogic.extractSurahNumber(""), -1, "فارغ");

        // --- الامتداد والصيغ ---
        eq(RenameLogic.splitExtension("1.JPG")[1], ".JPG", "حفظ حالة الامتداد");
        eq(RenameLogic.splitExtension("114")[1], "", "بلا امتداد");
        eq(RenameLogic.splitExtension(".nomedia")[1], "", "مخفي بلا امتداد");
        eq(RenameLogic.padded(1), "001", "حشو 1");
        eq(RenameLogic.padded(36), "036", "حشو 36");
        eq(RenameLogic.padded(114), "114", "حشو 114");
        eq(RenameLogic.targetName("1.jpg", RenameLogic.FORMAT_NUM_NAME),
                "001 - الفاتحة.jpg", "صيغة الرقم + الاسم");
        eq(RenameLogic.targetName("36.mp3", RenameLogic.FORMAT_NAME_ONLY),
                "يس.mp3", "صيغة الاسم فقط");
        eq(RenameLogic.targetName("114.png", RenameLogic.FORMAT_NAME_NUM),
                "الناس - 114.png", "صيغة الاسم + الرقم");
        eq(RenameLogic.targetName("photo.jpg", RenameLogic.FORMAT_NUM_NAME),
                null, "مجهول لا هدف له");

        // --- التخطيط والتعارضات ---
        List<RenameLogic.PlanItem> plan = RenameLogic.plan(
                Arrays.asList("2.jpg", "1.jpg", "notes.txt", "001 - الفاتحة.png"),
                RenameLogic.FORMAT_NUM_NAME);
        eq(plan.size(), 4, "حجم الخطة");
        // الترتيب برقم السورة: 1.jpg ثم 001 - الفاتحة.png ثم 2.jpg ثم المجهول
        eq(plan.get(0).oldName, "001 - الفاتحة.png", "الأول أبجديًا عند تساوي الرقم");
        eq(plan.get(0).status, RenameLogic.STATUS_ALREADY, "صحيح بالفعل");
        eq(plan.get(1).oldName, "1.jpg", "الثاني 1.jpg");
        eq(plan.get(1).newName, "001 - الفاتحة.jpg", "هدف 1.jpg بامتداده");
        eq(plan.get(1).status, RenameLogic.STATUS_READY, "جاهز");
        eq(plan.get(2).newName, "002 - البقرة.jpg", "هدف 2.jpg");
        eq(plan.get(3).status, RenameLogic.STATUS_UNKNOWN, "notes مجهول");
        eq(plan.get(3).newName, null, "المجهول بلا اسم جديد");

        // تعارض حقيقي: ملفان لنفس السورة ونفس الامتداد
        List<RenameLogic.PlanItem> conflict = RenameLogic.plan(
                Arrays.asList("1.jpg", "01.jpg"), RenameLogic.FORMAT_NUM_NAME);
        eq(conflict.get(0).newName, "001 - الفاتحة.jpg", "الأول يأخذ الاسم");
        eq(conflict.get(1).newName, "001 - الفاتحة (2).jpg", "الثاني يأخذ لاحقة (2)");

        // صيغة الاسم فقط مع تعارض
        List<RenameLogic.PlanItem> nameOnly = RenameLogic.plan(
                Arrays.asList("112.mp3", "112 (1).mp3"), RenameLogic.FORMAT_NAME_ONLY);
        eq(nameOnly.get(0).newName, "الإخلاص.mp3", "اسم فقط");
        eq(nameOnly.get(1).newName, "الإخلاص (2).mp3", "اسم فقط مع لاحقة");

        // قائمة فارغة وnull لا تنهار
        eq(RenameLogic.plan(null, 0).size(), 0, "خطة null");
        eq(RenameLogic.plan(Arrays.asList(), 0).size(), 0, "خطة فارغة");

        System.out.println("كل الاختبارات ناجحة: " + passed);
    }
}
