package com.mohamed.quranrenamer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * مسمّي سور القرآن: يعيد تسمية ملفات السور المرقّمة (1..114) بأسماء السور.
 * اختيار المجلد/الملفات عبر منتقي أندرويد الرسمي (SAF) دون أي صلاحيات،
 * مع معاينة كاملة قبل التنفيذ، وعدم الكتابة فوق ملف موجود، وزر تراجع.
 */
public class MainActivity extends Activity {
    private static final int REQ_TREE = 10;
    private static final int REQ_FILES = 11;

    private static final int BG = Color.parseColor("#FAF7F0");
    private static final int CARD = Color.parseColor("#FFFFFF");
    private static final int GREEN = Color.parseColor("#14532D");
    private static final int GREEN_LIGHT = Color.parseColor("#E7F0E9");
    private static final int GOLD = Color.parseColor("#9A7B1C");
    private static final int TEXT = Color.parseColor("#1B2A20");
    private static final int MUTED = Color.parseColor("#6B7268");
    private static final int BORDER = Color.parseColor("#E3DCC8");

    private static final int MODE_NONE = 0;
    private static final int MODE_FOLDER = 1;
    private static final int MODE_FILES = 2;

    private static final class Entry {
        Uri uri;
        String name;
        int flags; // -1 إن لم يعرفها المزوّد
        Entry(Uri uri, String name, int flags) {
            this.uri = uri; this.name = name; this.flags = flags;
        }
    }

    private SharedPreferences prefs;
    private int format = RenameLogic.FORMAT_NUM_NAME;
    private int mode = MODE_NONE;
    private Uri treeUri;
    private String sourceLabel = "";
    private final List<Entry> entries = new ArrayList<Entry>();
    private List<RenameLogic.PlanItem> plan = new ArrayList<RenameLogic.PlanItem>();
    private int subfolderCount = 0;
    private volatile boolean busy = false;

    private TextView statusText, summaryText, emptyText;
    private Button pickFolderBtn, pickFilesBtn, renameBtn, undoBtn;
    private ProgressBar progress;
    private PreviewAdapter adapter;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("quran_renamer", MODE_PRIVATE);
        try {
            format = prefs.getInt("format", RenameLogic.FORMAT_NUM_NAME);
            if (format < 0 || format > 2) format = RenameLogic.FORMAT_NUM_NAME;
        } catch (Throwable t) { format = RenameLogic.FORMAT_NUM_NAME; }
        try {
            buildUi();
        } catch (Throwable t) {
            // ملاذ أخير يعرض سبب الخطأ بدل الانهيار المتكرر
            TextView fallback = new TextView(this);
            fallback.setText("مسمّي سور القرآن\nحدث خطأ في تحميل الواجهة: "
                    + t.getClass().getSimpleName()
                    + (t.getMessage() != null ? " — " + t.getMessage() : ""));
            fallback.setTextSize(17);
            fallback.setTextColor(TEXT);
            fallback.setPadding(dp(24), dp(64), dp(24), dp(24));
            setContentView(fallback);
            return;
        }
        // إعادة فتح آخر مجلد تلقائيًا إن بقي إذنه محفوظًا
        try {
            String savedTree = prefs.getString("tree_uri", null);
            int lastMode = prefs.getInt("last_mode", MODE_NONE);
            if (savedTree != null && lastMode == MODE_FOLDER) {
                Uri uri = Uri.parse(savedTree);
                if (hasPersistedPermission(uri)) {
                    treeUri = uri;
                    loadFolder(uri);
                }
            }
        } catch (Throwable ignored) {}
        updateButtons();
    }

    // ---------- الواجهة ----------

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /**
     * حشوة الحواف من البداية (درس تطبيق الراديو): targetSdk 35 يفعّل
     * edge-to-edge على أندرويد 15 فيبدأ المحتوى تحت شريط الحالة.
     * نرسم خلف الشريطين بلون الخلفية، ونزيد حشوة الجذر بمقدار insets
     * النظام بالضبط فلا يتداخل أي عنصر مع شريطي الحالة والتنقل.
     */
    private void applySystemBarInsets(final View root) {
        // حماية كاملة: كود الحواف لا يمنع فتح الواجهة أبدًا مهما اختلف الجهاز.
        try {
        Window window = getWindow();
        window.setStatusBarColor(BG);
        window.setNavigationBarColor(BG);
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            // إنشاء الـ decor صراحة أولًا: استدعاء getInsetsController()
            // قبل setContentView يرمي NPE لأن mDecor يكون null (خطأ 1.0).
            View decor = window.getDecorView();
            WindowInsetsController controller =
                    decor != null ? decor.getWindowInsetsController() : null;
            if (controller != null) {
                // خلفية فاتحة: أيقونات شريط حالة داكنة
                controller.setSystemBarsAppearance(
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
            }
        } else {
            View decor = window.getDecorView();
            decor.setSystemUiVisibility(decor.getSystemUiVisibility()
                    | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
            return; // أندرويد 8-10: النظام يضع المحتوى أسفل الشريط أصلًا
        }
        final int baseSide = dp(16), baseTop = dp(12), baseBottom = dp(12);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                try {
                int top, bottom, left, right;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets bars = insets.getInsets(
                            WindowInsets.Type.statusBars()
                                    | WindowInsets.Type.navigationBars()
                                    | WindowInsets.Type.displayCutout());
                    top = bars.top; bottom = bars.bottom;
                    left = bars.left; right = bars.right;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bottom = insets.getSystemWindowInsetBottom();
                    left = insets.getSystemWindowInsetLeft();
                    right = insets.getSystemWindowInsetRight();
                }
                v.setPadding(baseSide + left, baseTop + top,
                        baseSide + right, baseBottom + bottom);
                } catch (Throwable ignored) {}
                return insets;
            }
        });
        root.requestApplyInsets();
        } catch (Throwable ignored) {
            // الحشوة الأساسية المضبوطة في buildUi تبقى كما هي
        }
    }

    private GradientDrawable rounded(int fill, int stroke, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    private Button makeButton(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        b.setTextColor(primary ? Color.WHITE : GREEN);
        b.setBackground(rounded(primary ? GREEN : CARD, primary ? 0 : GREEN, 14));
        b.setPadding(dp(12), dp(10), dp(12), dp(10));
        return b;
    }

    private TextView makeText(String text, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(12), dp(16), dp(12));
        applySystemBarInsets(root);

        TextView title = makeText("📖 مسمّي سور القرآن", 24, GREEN, true);
        root.addView(title);
        TextView subtitle = makeText(
                "اختر المجلد اللي فيه ملفات السور المرقّمة من 1 إلى 114، "
                        + "وهعرض لك الأسماء الجديدة قبل أي تغيير.",
                14, MUTED, false);
        subtitle.setPadding(0, dp(4), 0, dp(14));
        root.addView(subtitle);

        pickFolderBtn = makeButton("📁 اختيار مجلد الملفات", true);
        pickFolderBtn.setTextSize(18);
        pickFolderBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickFolder(); }
        });
        root.addView(pickFolderBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));

        pickFilesBtn = makeButton("أو اختيار ملفات متعددة", false);
        pickFilesBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickFiles(); }
        });
        LinearLayout.LayoutParams filesLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        filesLp.topMargin = dp(8);
        root.addView(pickFilesBtn, filesLp);

        statusText = makeText("لسه ما اخترتش مجلد أو ملفات.", 13, MUTED, false);
        statusText.setPadding(0, dp(10), 0, 0);
        root.addView(statusText);

        TextView formatLabel = makeText("صيغة الاسم الجديد:", 14, TEXT, true);
        formatLabel.setPadding(0, dp(12), 0, dp(2));
        root.addView(formatLabel);

        RadioGroup formatGroup = new RadioGroup(this);
        formatGroup.setOrientation(RadioGroup.HORIZONTAL);
        String[] formatLabels = {"001 - الفاتحة", "الفاتحة فقط", "الفاتحة - 001"};
        for (int i = 0; i < formatLabels.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(formatLabels[i]);
            rb.setTextSize(13);
            rb.setTextColor(TEXT);
            rb.setId(100 + i);
            rb.setChecked(i == format);
            formatGroup.addView(rb, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        formatGroup.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(RadioGroup group, int checkedId) {
                format = checkedId - 100;
                try { prefs.edit().putInt("format", format).apply(); } catch (Throwable ignored) {}
                refreshPreview();
            }
        });
        root.addView(formatGroup);

        summaryText = makeText("", 14, TEXT, true);
        summaryText.setPadding(0, dp(10), 0, dp(6));
        root.addView(summaryText);

        FrameLayout listFrame = new FrameLayout(this);
        listFrame.setBackground(rounded(CARD, BORDER, 14));
        ListView list = new ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(BORDER));
        list.setDividerHeight(dp(1));
        list.setPadding(dp(4), dp(4), dp(4), dp(4));
        adapter = new PreviewAdapter();
        list.setAdapter(adapter);
        listFrame.addView(list, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        emptyText = makeText("المعاينة هتظهر هنا بعد اختيار المجلد أو الملفات.",
                14, MUTED, false);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setPadding(dp(20), dp(20), dp(20), dp(20));
        listFrame.addView(emptyText, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams frameLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        frameLp.topMargin = dp(2);
        frameLp.bottomMargin = dp(10);
        root.addView(listFrame, frameLp);

        progress = new ProgressBar(this);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        LinearLayout.LayoutParams progLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        progLp.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(progress, progLp);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        renameBtn = makeButton("إعادة التسمية", true);
        renameBtn.setTextSize(18);
        renameBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmRename(); }
        });
        bottom.addView(renameBtn, new LinearLayout.LayoutParams(0, dp(56), 2f));
        undoBtn = makeButton("↩ تراجع", false);
        undoBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmUndo(); }
        });
        LinearLayout.LayoutParams undoLp = new LinearLayout.LayoutParams(0, dp(56), 1f);
        undoLp.setMarginStart(dp(8));
        bottom.addView(undoBtn, undoLp);
        root.addView(bottom);

        setContentView(root);
    }

    private final class PreviewAdapter extends BaseAdapter {
        @Override public int getCount() { return plan.size(); }
        @Override public Object getItem(int position) { return plan.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout row;
            TextView oldLine, newLine;
            if (convertView instanceof LinearLayout) {
                row = (LinearLayout) convertView;
                oldLine = (TextView) row.getChildAt(0);
                newLine = (TextView) row.getChildAt(1);
            } else {
                row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(12), dp(8), dp(12), dp(8));
                oldLine = makeText("", 14, TEXT, false);
                oldLine.setSingleLine(true);
                oldLine.setEllipsize(TextUtils.TruncateAt.END);
                newLine = makeText("", 15, GREEN, true);
                newLine.setSingleLine(true);
                newLine.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(oldLine);
                row.addView(newLine);
            }
            RenameLogic.PlanItem item = plan.get(position);
            oldLine.setText(item.oldName);
            if (item.status == RenameLogic.STATUS_READY) {
                oldLine.setTextColor(MUTED);
                newLine.setText("← " + item.newName);
                newLine.setTextColor(GREEN);
            } else if (item.status == RenameLogic.STATUS_ALREADY) {
                oldLine.setTextColor(TEXT);
                newLine.setText("✓ اسمه صحيح بالفعل");
                newLine.setTextColor(GOLD);
            } else {
                oldLine.setTextColor(MUTED);
                newLine.setText("غير معروف الرقم — لن يُلمس");
                newLine.setTextColor(MUTED);
            }
            return row;
        }
    }

    // ---------- اختيار المجلد / الملفات ----------

    private void pickFolder() {
        if (busy) return;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_TREE);
        } catch (Throwable t) {
            toast("تعذّر فتح منتقي المجلدات على هذا الجهاز.");
        }
    }

    private void pickFiles() {
        if (busy) return;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_FILES);
        } catch (Throwable t) {
            toast("تعذّر فتح منتقي الملفات على هذا الجهاز.");
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        if (requestCode == REQ_TREE) {
            Uri uri = data.getData();
            if (uri == null) return;
            takePersistable(uri, data.getFlags());
            treeUri = uri;
            try {
                prefs.edit().putString("tree_uri", uri.toString())
                        .putInt("last_mode", MODE_FOLDER).apply();
            } catch (Throwable ignored) {}
            loadFolder(uri);
        } else if (requestCode == REQ_FILES) {
            List<Uri> uris = new ArrayList<Uri>();
            ClipData clip = data.getClipData();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    Uri u = clip.getItemAt(i).getUri();
                    if (u != null) uris.add(u);
                }
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
            if (uris.isEmpty()) return;
            for (Uri u : uris) takePersistable(u, data.getFlags());
            try { prefs.edit().putInt("last_mode", MODE_FILES).apply(); }
            catch (Throwable ignored) {}
            loadFiles(uris);
        }
    }

    private void takePersistable(Uri uri, int flags) {
        try {
            int take = flags & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            if (take != 0) getContentResolver().takePersistableUriPermission(uri, take);
        } catch (Throwable ignored) {}
    }

    private boolean hasPersistedPermission(Uri uri) {
        try {
            for (UriPermission p : getContentResolver().getPersistedUriPermissions()) {
                if (p.getUri().equals(uri) && p.isWritePermission()) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    // ---------- تحميل القائمة ----------

    private void setBusy(final boolean value) {
        busy = value;
        runOnUiThread(new Runnable() {
            @Override public void run() {
                progress.setVisibility(value ? View.VISIBLE : View.GONE);
                updateButtons();
            }
        });
    }

    private void loadFolder(final Uri uri) {
        setBusy(true);
        statusText.setText("جارٍ قراءة المجلد…");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final List<Entry> loaded = new ArrayList<Entry>();
                    final int[] subfolders = new int[1];
                    String label = readFolder(uri, loaded, subfolders);
                    final String folderLabel = label;
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            mode = MODE_FOLDER;
                            sourceLabel = folderLabel;
                            entries.clear();
                            entries.addAll(loaded);
                            subfolderCount = subfolders[0];
                            statusText.setText("المجلد: " + folderLabel
                                    + " — " + loaded.size() + " ملف");
                            refreshPreview();
                        }
                    });
                } catch (final Throwable t) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            statusText.setText("تعذّرت قراءة المجلد. جرّب اختياره من جديد.");
                            toast("تعذّرت قراءة المجلد: " + shortError(t));
                        }
                    });
                } finally {
                    setBusy(false);
                }
            }
        }).start();
    }

    /** يقرأ ملفات المستوى الأول من المجلد ويعيد اسمه المعروض. */
    private String readFolder(Uri uri, List<Entry> out, int[] subfolders) throws Exception {
        ContentResolver cr = getContentResolver();
        String treeDocId = DocumentsContract.getTreeDocumentId(uri);
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(uri, treeDocId);
        String[] projection = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_FLAGS,
        };
        Cursor cursor = cr.query(childrenUri, projection, null, null, null);
        if (cursor == null) throw new IllegalStateException("لا رد من مزوّد الملفات");
        try {
            while (cursor.moveToNext()) {
                String docId = cursor.getString(0);
                String name = cursor.getString(1);
                String mime = cursor.getString(2);
                int flags = cursor.isNull(3) ? -1 : cursor.getInt(3);
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    subfolders[0]++;
                    continue;
                }
                if (docId == null || name == null) continue;
                Uri docUri = DocumentsContract.buildDocumentUriUsingTree(uri, docId);
                out.add(new Entry(docUri, name, flags));
            }
        } finally {
            cursor.close();
        }
        String label = queryDisplayName(
                DocumentsContract.buildDocumentUriUsingTree(uri, treeDocId));
        return label != null ? label : "المجلد المختار";
    }

    private void loadFiles(final List<Uri> uris) {
        setBusy(true);
        statusText.setText("جارٍ قراءة الملفات المختارة…");
        new Thread(new Runnable() {
            @Override public void run() {
                final List<Entry> loaded = new ArrayList<Entry>();
                for (Uri u : uris) {
                    String name = queryDisplayName(u);
                    if (name == null) continue;
                    loaded.add(new Entry(u, name, queryFlags(u)));
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        mode = MODE_FILES;
                        sourceLabel = "ملفات مختارة";
                        entries.clear();
                        entries.addAll(loaded);
                        subfolderCount = 0;
                        statusText.setText("اخترت " + loaded.size() + " ملفًا.");
                        refreshPreview();
                    }
                });
                setBusy(false);
            }
        }).start();
    }

    private String queryDisplayName(Uri uri) {
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(uri,
                    new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) {
                return cursor.getString(0);
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        return null;
    }

    private int queryFlags(Uri uri) {
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(uri,
                    new String[]{DocumentsContract.Document.COLUMN_FLAGS}, null, null, null);
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) {
                return cursor.getInt(0);
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        return -1;
    }

    // ---------- المعاينة ----------

    private int countStatus(int status) {
        int n = 0;
        for (RenameLogic.PlanItem item : plan) if (item.status == status) n++;
        return n;
    }

    private void refreshPreview() {
        List<String> names = new ArrayList<String>();
        for (Entry e : entries) names.add(e.name);
        plan = RenameLogic.plan(names, format);
        if (adapter != null) adapter.notifyDataSetChanged();
        if (emptyText != null) {
            emptyText.setVisibility(plan.isEmpty() ? View.VISIBLE : View.GONE);
            if (plan.isEmpty() && mode != MODE_NONE) {
                emptyText.setText("لا ملفات هنا. اختر مجلدًا فيه ملفات السور المرقّمة.");
            }
        }
        if (mode == MODE_NONE) {
            summaryText.setText("");
        } else {
            StringBuilder sb = new StringBuilder();
            sb.append("جاهز لإعادة التسمية: ").append(countStatus(RenameLogic.STATUS_READY));
            sb.append("  •  صحيح بالفعل: ").append(countStatus(RenameLogic.STATUS_ALREADY));
            sb.append("  •  غير معروف: ").append(countStatus(RenameLogic.STATUS_UNKNOWN));
            if (subfolderCount > 0) {
                sb.append("\n(تم تجاهل ").append(subfolderCount)
                        .append(" مجلد فرعي — افتحه بنفسك لو الملفات جواه)");
            }
            summaryText.setText(sb.toString());
        }
        updateButtons();
    }

    private void updateButtons() {
        boolean ready = !busy && countStatus(RenameLogic.STATUS_READY) > 0;
        if (renameBtn != null) {
            renameBtn.setEnabled(ready);
            renameBtn.setAlpha(ready ? 1f : 0.45f);
        }
        boolean canUndo = !busy && loadUndo().length() > 0;
        if (undoBtn != null) {
            undoBtn.setEnabled(canUndo);
            undoBtn.setAlpha(canUndo ? 1f : 0.45f);
        }
        if (pickFolderBtn != null) pickFolderBtn.setEnabled(!busy);
        if (pickFilesBtn != null) pickFilesBtn.setEnabled(!busy);
    }

    // ---------- تنفيذ إعادة التسمية ----------

    private void confirmRename() {
        final int ready = countStatus(RenameLogic.STATUS_READY);
        if (ready == 0 || busy) return;
        new AlertDialog.Builder(this)
                .setTitle("إعادة تسمية الملفات")
                .setMessage("هيتم إعادة تسمية " + ready + " ملف"
                        + (mode == MODE_FOLDER ? " في مجلد «" + sourceLabel + "»" : "")
                        + " بالأسماء المعروضة في المعاينة.\n"
                        + "الملفات غير المعروفة والصحيحة بالفعل مش هتتلمس، "
                        + "ومفيش ملف هيتكتب فوقه. وتقدر تتراجع بعدها بزر «تراجع».")
                .setPositiveButton("تنفيذ", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { executeRename(); }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void executeRename() {
        setBusy(true);
        statusText.setText("جارٍ إعادة التسمية…");
        new Thread(new Runnable() {
            @Override public void run() {
                final StringBuilder report = new StringBuilder();
                try {
                    // في وضع المجلد نعيد القراءة طازجة حتى لا نعمل على قائمة قديمة
                    if (mode == MODE_FOLDER && treeUri != null) {
                        List<Entry> fresh = new ArrayList<Entry>();
                        int[] sub = new int[1];
                        readFolder(treeUri, fresh, sub);
                        entries.clear();
                        entries.addAll(fresh);
                        subfolderCount = sub[0];
                    }
                    List<String> names = new ArrayList<String>();
                    for (Entry e : entries) names.add(e.name);
                    List<RenameLogic.PlanItem> execPlan = RenameLogic.plan(names, format);

                    JSONArray undo = new JSONArray();
                    int renamed = 0;
                    List<String> skipped = new ArrayList<String>();
                    boolean[] used = new boolean[entries.size()];

                    for (RenameLogic.PlanItem item : execPlan) {
                        if (item.status != RenameLogic.STATUS_READY) continue;
                        Entry entry = matchEntry(item.oldName, used);
                        if (entry == null) {
                            skipped.add(item.oldName + ": لم يعد موجودًا");
                            continue;
                        }
                        if (entry.flags >= 0
                                && (entry.flags & DocumentsContract.Document
                                        .FLAG_SUPPORTS_RENAME) == 0) {
                            skipped.add(item.oldName + ": المزوّد لا يدعم إعادة التسمية");
                            continue;
                        }
                        try {
                            Uri newUri = DocumentsContract.renameDocument(
                                    getContentResolver(), entry.uri, item.newName);
                            if (newUri == null) {
                                skipped.add(item.oldName + ": رفض المزوّد إعادة التسمية");
                                continue;
                            }
                            String actual = queryDisplayName(newUri);
                            if (actual == null) actual = item.newName;
                            JSONObject rec = new JSONObject();
                            rec.put("uri", newUri.toString());
                            rec.put("old", item.oldName);
                            rec.put("new", actual);
                            undo.put(rec);
                            entry.uri = newUri;
                            entry.name = actual;
                            renamed++;
                        } catch (Throwable t) {
                            skipped.add(item.oldName + ": " + shortError(t));
                        }
                    }

                    if (renamed > 0) saveUndo(undo);
                    report.append("تمت إعادة تسمية ").append(renamed).append(" ملف بنجاح.");
                    if (!skipped.isEmpty()) {
                        report.append("\n\nتُخطي ").append(skipped.size()).append(" ملف:");
                        for (int i = 0; i < skipped.size() && i < 10; i++) {
                            report.append("\n• ").append(skipped.get(i));
                        }
                        if (skipped.size() > 10) {
                            report.append("\n• …و").append(skipped.size() - 10).append(" غيرها");
                        }
                    }
                    int unknown = 0, already = 0;
                    for (RenameLogic.PlanItem item : execPlan) {
                        if (item.status == RenameLogic.STATUS_UNKNOWN) unknown++;
                        if (item.status == RenameLogic.STATUS_ALREADY) already++;
                    }
                    if (already > 0) {
                        report.append("\n\n").append(already)
                                .append(" ملف كان اسمه صحيحًا بالفعل فلم يُلمس.");
                    }
                    if (unknown > 0) {
                        report.append("\n").append(unknown)
                                .append(" ملف غير معروف الرقم فلم يُلمس.");
                    }
                    if (renamed > 0) {
                        report.append("\n\nتقدر ترجع الأسماء الأصلية بزر «تراجع».");
                    }
                } catch (Throwable t) {
                    report.append("حدث خطأ أثناء إعادة التسمية: ").append(shortError(t));
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        statusText.setText(mode == MODE_FOLDER
                                ? "المجلد: " + sourceLabel + " — " + entries.size() + " ملف"
                                : "اخترت " + entries.size() + " ملفًا.");
                        refreshPreview();
                        showReport("نتيجة إعادة التسمية", report.toString());
                    }
                });
                setBusy(false);
            }
        }).start();
    }

    /** يطابق عنصر خطة بملف فعلي بنفس الاسم لم يُستخدم بعد (تكرار الأسماء في وضع الملفات). */
    private Entry matchEntry(String name, boolean[] used) {
        for (int i = 0; i < entries.size(); i++) {
            if (!used[i] && entries.get(i).name.equals(name)) {
                used[i] = true;
                return entries.get(i);
            }
        }
        return null;
    }

    // ---------- التراجع ----------

    private JSONArray loadUndo() {
        try {
            String raw = prefs.getString("undo_json", null);
            if (raw != null) return new JSONArray(raw);
        } catch (Throwable ignored) {}
        return new JSONArray();
    }

    private void saveUndo(JSONArray undo) {
        try { prefs.edit().putString("undo_json", undo.toString()).apply(); }
        catch (Throwable ignored) {}
    }

    private void confirmUndo() {
        final int count = loadUndo().length();
        if (count == 0 || busy) return;
        new AlertDialog.Builder(this)
                .setTitle("التراجع عن آخر عملية")
                .setMessage("هيتم إرجاع " + count + " ملف لأسمائها الأصلية قبل آخر إعادة تسمية.")
                .setPositiveButton("تراجع", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { executeUndo(); }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void executeUndo() {
        setBusy(true);
        statusText.setText("جارٍ التراجع…");
        new Thread(new Runnable() {
            @Override public void run() {
                final StringBuilder report = new StringBuilder();
                JSONArray undo = loadUndo();
                JSONArray remaining = new JSONArray();
                int restored = 0;
                List<String> skipped = new ArrayList<String>();
                for (int i = 0; i < undo.length(); i++) {
                    JSONObject rec = undo.optJSONObject(i);
                    if (rec == null) continue;
                    String uriStr = rec.optString("uri", "");
                    String oldName = rec.optString("old", "");
                    String newName = rec.optString("new", "");
                    try {
                        Uri uri = Uri.parse(uriStr);
                        String current = queryDisplayName(uri);
                        if (current == null) {
                            skipped.add(newName + ": لم يعد موجودًا");
                            continue;
                        }
                        if (!current.equals(newName)) {
                            skipped.add(newName + ": تغيّر اسمه بعد العملية فلم يُلمس");
                            continue;
                        }
                        Uri back = DocumentsContract.renameDocument(
                                getContentResolver(), uri, oldName);
                        if (back == null) {
                            skipped.add(newName + ": رفض المزوّد إرجاع الاسم");
                            remaining.put(rec);
                            continue;
                        }
                        String actual = queryDisplayName(back);
                        // تحديث القائمة المعروضة إن كان الملف فيها
                        for (Entry e : entries) {
                            if (e.uri.equals(uri)) {
                                e.uri = back;
                                e.name = actual != null ? actual : oldName;
                            }
                        }
                        restored++;
                    } catch (Throwable t) {
                        skipped.add(newName + ": " + shortError(t));
                        remaining.put(rec);
                    }
                }
                saveUndo(remaining);
                report.append("تم إرجاع ").append(restored).append(" ملف لأسمائها الأصلية.");
                if (!skipped.isEmpty()) {
                    report.append("\n\nتُخطي ").append(skipped.size()).append(" ملف:");
                    for (int i = 0; i < skipped.size() && i < 10; i++) {
                        report.append("\n• ").append(skipped.get(i));
                    }
                    if (skipped.size() > 10) {
                        report.append("\n• …و").append(skipped.size() - 10).append(" غيرها");
                    }
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        // في وضع المجلد نعيد القراءة لتعكس الأسماء المرجعة
                        if (mode == MODE_FOLDER && treeUri != null) {
                            loadFolder(treeUri);
                        } else {
                            refreshPreview();
                        }
                        showReport("نتيجة التراجع", report.toString());
                    }
                });
                setBusy(false);
            }
        }).start();
    }

    // ---------- مساعدات ----------

    private void showReport(String title, String message) {
        try {
            new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setMessage(message)
                    .setPositiveButton("تمام", null)
                    .show();
        } catch (Throwable ignored) {}
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private String shortError(Throwable t) {
        String msg = t.getMessage();
        return t.getClass().getSimpleName()
                + (msg != null && msg.length() > 0 ? " — " + msg : "");
    }
}
