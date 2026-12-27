package com.mohamed.quranrenamer;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ActivityController;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE)
public class LaunchTest {

    private String allText(View v) {
        StringBuilder sb = new StringBuilder();
        if (v instanceof TextView) sb.append(((TextView) v).getText()).append('\n');
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) sb.append(allText(g.getChildAt(i)));
        }
        return sb.toString();
    }

    private void launchAndAssert(String label) {
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        c.create().start().resume().visible();
        MainActivity a = c.get();
        View content = a.findViewById(android.R.id.content);
        String text = allText(content);
        System.out.println("=== " + label + " ===\n" + text);
        assertFalse(label + ": fallback screen shown!", text.contains("حدث خطأ في تحميل الواجهة"));
        assertTrue(label + ": title missing", text.contains("مسمّي سور القرآن"));
        assertTrue(label + ": pick-folder button missing", text.contains("اختيار مجلد الملفات"));
        assertTrue(label + ": rename button missing", text.contains("إعادة التسمية"));
        c.pause().stop().destroy();
    }

    @Test @Config(sdk = 30)
    public void launch30() { launchAndAssert("sdk30"); }

    @Test @Config(sdk = 33)
    public void launch33() { launchAndAssert("sdk33"); }

    @Test @Config(sdk = 35)
    public void launch35() { launchAndAssert("sdk35"); }
}
