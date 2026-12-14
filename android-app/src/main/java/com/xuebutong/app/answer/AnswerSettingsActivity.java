package com.xuebutong.app.answer;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import com.xuebutong.app.data.AppStore;
import com.xuebutong.app.overlay.OverlayService;

public final class AnswerSettingsActivity extends Activity {
  public static final String PREFS = "answer_display";
  private SharedPreferences prefs;
  private AppStore store;
  private LinearLayout body;
  private TextView preview;
  public static final String COPY_ON_TAP = "copyOnTap";
  private static final String TRANSPARENT = "transparentAnswer";
  private Spinner timeout, columns, copyChoice;
  private CheckBox showQuestion, showModel, showSource, showAnalysis, toolbar;
  private EditText template;
  private LinearLayout copyOptions;
  private boolean building;
  private SeekBar width, font, spacing, opacity;
  private Switch transparent, copy;
  private EditText background, color;
  private LinearLayout backgroundOptions;
  private int ink, muted, surface, canvas, red;
  private boolean dark;
  private final int[] times = {0, 10, 30, 60};

  private int dp(float n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  private TextView text(String value, int size) {
    TextView t = new TextView(this);
    t.setText(value);
    t.setTextSize(size);
    t.setTextColor(ink);
    return t;
  }

  private Spinner choice(String label, String[] options, int selected) {
    body.addView(text(label, 14));
    Spinner s = new Spinner(this);
    ArrayAdapter<String> a =
        new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, options);
    s.setAdapter(a);
    s.setSelection(selected);
    body.addView(s);
    return s;
  }

  private SeekBar slider(String label, int min, int max, int value) {
    TextView t = text("", 14);
    t.setPadding(0, dp(7), 0, 0);
    body.addView(t);
    SeekBar bar = new SeekBar(this);
    bar.setContentDescription(label);
    bar.setMinimumHeight(dp(36));
    bar.setMax(max - min);
    bar.setProgress(Math.max(0, Math.min(max - min, value - min)));
    body.addView(bar);
    Runnable labelUpdate =
        () ->
            t.setText(
                label + "   " + (bar.getProgress() + min) + (label.equals("字号") ? " sp" : "%"));
    labelUpdate.run();
    bar.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onProgressChanged(SeekBar b, int p, boolean user) {
            labelUpdate.run();
            updatePreview();
          }

          public void onStartTrackingTouch(SeekBar b) {}

          public void onStopTrackingTouch(SeekBar b) {}
        });
    return bar;
  }

  private GradientDrawable rounded(int color, int radius) {
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(color);
    bg.setCornerRadius(dp(radius));
    return bg;
  }

  private LinearLayout card(LinearLayout parent) {
    LinearLayout result = new LinearLayout(this);
    result.setOrientation(LinearLayout.VERTICAL);
    result.setPadding(dp(16), dp(8), dp(16), dp(8));
    result.setBackground(rounded(surface, 15));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.bottomMargin = dp(12);
    parent.addView(result, lp);
    return result;
  }

  private Switch toggle(String title, String hint, boolean checked) {
    Switch button = new Switch(this);
    button.setText(title);
    button.setTextSize(16);
    button.setTextColor(ink);
    button.setMinHeight(dp(42));
    button.setChecked(checked);
    body.addView(button, new LinearLayout.LayoutParams(-1, -2));
    TextView help = text(hint, 12);
    help.setTextColor(muted);
    help.setPadding(0, 0, 0, dp(9));
    body.addView(help);
    return button;
  }

  private EditText colorField(String label, String value, int fallback) {
    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER_VERTICAL);
    body.addView(row, new LinearLayout.LayoutParams(-1, dp(48)));
    EditText input = new EditText(this);
    input.setSingleLine(true);
    input.setTextSize(14);
    input.setTextColor(ink);
    input.setText(value);
    input.setContentDescription(label);
    input.setBackground(rounded(canvas, 8));
    input.setPadding(dp(10), 0, dp(8), 0);
    View mark = new View(this);
    TextView title = text(label, 14);
    row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
    row.addView(input, new LinearLayout.LayoutParams(dp(100), dp(36)));
    FrameLayout target = new FrameLayout(this);
    target.setContentDescription("选择" + label);
    target.addView(mark, new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER));
    row.addView(target, new LinearLayout.LayoutParams(dp(46), dp(46)));
    Runnable refresh =
        () -> {
          GradientDrawable chip =
              rounded(parseColor(input.getText().toString().trim(), fallback), 14);
          chip.setStroke(dp(1), 0x55777777);
          mark.setBackground(chip);
        };
    refresh.run();
    target.setOnClickListener(v -> showColorPicker(input, "选择" + label, fallback));
    title.setOnClickListener(v -> target.performClick());
    input.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence v, int st, int n, int a) {}

          public void onTextChanged(CharSequence v, int st, int b, int n) {}

          public void afterTextChanged(Editable e) {
            refresh.run();
            updatePreview();
          }
        });
    return input;
  }

  public static int backgroundColor(SharedPreferences prefs) {
    if (prefs.getBoolean(TRANSPARENT, true)) return Color.TRANSPARENT;
    return withOpacity(
        parseColor(prefs.getString("background", "#181818"), 0xff181818),
        prefs.getInt("opacity", 90));
  }

  private static int withOpacity(int bg, int percent) {
    return Color.argb(
        Math.round(Math.max(0, Math.min(100, percent)) * 2.55f),
        Color.red(bg),
        Color.green(bg),
        Color.blue(bg));
  }

  public static void applyShadow(TextView text) {
    int c = text.getCurrentTextColor();
    float unit = text.getResources().getDisplayMetrics().density;
    boolean light = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) > 134000;
    text.setShadowLayer(1.8f * unit, 0, 0.65f * unit, light ? 0xef161321 : 0xeaffffff);
  }

  @Override
  public void onCreate(Bundle state) {
    dark = (getResources().getConfiguration().uiMode & 48) == 32;
    if (dark) setTheme(android.R.style.Theme_Material_NoActionBar);
    super.onCreate(state);
    ink = dark ? 0xfff7f7fc : 0xff242330;
    surface = dark ? 0xff212228 : Color.WHITE;
    canvas = dark ? 0xff141519 : 0xfff8f8fa;
    muted = dark ? 0xffb0b2bd : 0xff6b6c70;
    red = dark ? 0xffff8585 : 0xffbe2535;
    getWindow().setStatusBarColor(canvas);
    getWindow().setNavigationBarColor(canvas);
    getWindow()
        .getDecorView()
        .setSystemUiVisibility(
            dark
                ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | (android.os.Build.VERSION.SDK_INT >= 26
                        ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                        : 0));
    prefs = getSharedPreferences(PREFS, 0);
    store = new AppStore(this);
    build();
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (OverlayService.isRunning()) {
      Intent i = new Intent(this, OverlayService.class);
      i.setAction(OverlayService.ACTION_HIDE_ANSWER_SETTINGS);
      startService(i);
    }
  }

  @Override
  protected void onPause() {
    notifyOverlay();
    super.onPause();
  }

  private CheckBox check(String title, String key, boolean defaultValue) {
    CheckBox option = new CheckBox(this);
    option.setText(title);
    option.setMinHeight(dp(40));
    option.setTextSize(15);
    option.setTextColor(ink);
    option.setChecked(prefs.getBoolean(key, defaultValue));
    option.setOnCheckedChangeListener((button, checked) -> updatePreview());
    body.addView(option, new LinearLayout.LayoutParams(-1, -2));
    return option;
  }

  private void build() {
    building = true;
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(canvas);
    TextView title = text("‹    答案显示设置", 20);
    title.setTypeface(null, Typeface.BOLD);
    title.setPadding(dp(18), dp(12), 0, dp(14));
    title.setOnClickListener(v -> finish());
    root.addView(title, new LinearLayout.LayoutParams(-1, -2));
    LinearLayout head = new LinearLayout(this);
    head.setOrientation(LinearLayout.VERTICAL);
    head.setPadding(dp(16), 0, dp(16), 0);
    root.addView(head);
    LinearLayout sample = card(head);
    sample.setGravity(Gravity.CENTER_HORIZONTAL);
    TextView previewTitle = text("实时预览", 12);
    previewTitle.setTextColor(muted);
    sample.addView(previewTitle);
    preview = text("AC", 18);
    preview.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    preview.setGravity(Gravity.CENTER);
    preview.setMinHeight(dp(40));
    preview.setMinWidth(dp(42));
    preview.setIncludeFontPadding(false);
    preview.setMaxHeight(dp(116));
    preview.setEllipsize(android.text.TextUtils.TruncateAt.END);
    preview.setPadding(dp(10), dp(6), dp(10), dp(6));
    sample.addView(preview, new LinearLayout.LayoutParams(-2, -2));
    ScrollView scroll = new ScrollView(this);
    LinearLayout stack = new LinearLayout(this);
    stack.setOrientation(LinearLayout.VERTICAL);
    stack.setPadding(dp(16), 0, dp(16), dp(12));
    // 横屏和大字体下让预览一起滚动，保证设置与保存按钮可达。
    if (getResources().getConfiguration().screenHeightDp < 560
        || getResources().getConfiguration().fontScale > 1.2f) {
      head.removeView(sample);
      stack.addView(sample);
    }
    scroll.addView(stack);

    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    body = card(stack);
    LinearLayout header = new LinearLayout(this);
    header.setGravity(Gravity.CENTER_VERTICAL);
    body.addView(header, new LinearLayout.LayoutParams(-1, -2));
    TextView label = text("显示内容", 16);
    label.setTypeface(null, Typeface.BOLD);
    header.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
    TextView restore = text("恢复旧版显示", 14);
    restore.setTextColor(red);
    restore.setGravity(Gravity.CENTER);
    restore.setMinHeight(dp(44));
    restore.setPadding(dp(8), 0, dp(2), 0);
    restore.setOnClickListener(v -> restorePrevious());
    header.addView(restore);
    showQuestion = check("题目", "showQuestion", false);
    showAnalysis = check("解析", "showAnalysis", false);
    showModel = check("模型名称", "showModel", false);
    showSource = check("答案来源", "showSource", false);
    toolbar = check("操作栏", "showToolbar", false);
    body = card(stack);
    transparent = toggle("透明背景", "关闭后可调整背景颜色和不透明度。", prefs.getBoolean(TRANSPARENT, true));
    LinearLayout controls = body;
    backgroundOptions = new LinearLayout(this);
    backgroundOptions.setOrientation(LinearLayout.VERTICAL);
    controls.addView(backgroundOptions, new LinearLayout.LayoutParams(-1, -2));
    body = backgroundOptions;
    background = colorField("背景颜色", prefs.getString("background", "#181818"), 0xff181818);
    opacity = slider("背景不透明度", 0, 100, prefs.getInt("opacity", 90));
    body = controls;
    copy = toggle("开启复制", "开启后点答案复制，显示操作栏时用复制按钮。点悬浮球可收起答案。", prefs.getBoolean(COPY_ON_TAP, false));
    copyOptions = new LinearLayout(this);
    copyOptions.setOrientation(LinearLayout.VERTICAL);
    controls.addView(copyOptions, new LinearLayout.LayoutParams(-1, -2));
    body = copyOptions;
    copyChoice =
        choice(
            "复制内容",
            new String[] {"只复制答案", "复制完整显示内容"},
            prefs.getBoolean("copyOnlyAnswer", true) ? 0 : 1);
    copy.setOnCheckedChangeListener((button, on) -> updatePreview());
    transparent.setOnCheckedChangeListener((btn, on) -> updatePreview());
    body = card(stack);
    color =
        colorField(
            "文字颜色",
            prefs.getString("color", store.stringSetting("answerTextColor", "#D4AF37")),
            0xffd4af37);
    font = slider("字号", 10, 32, prefs.getInt("font", 18));
    spacing = slider("行间距", 100, 180, prefs.getInt("spacing", 115));
    width = slider("长答案最大宽度", 40, 100, prefs.getInt("width", 80));
    columns =
        choice(
            "多模型排列",
            new String[] {"分段排列", "并排（空间不足时自动分段）"},
            prefs.getBoolean("showColumns", false) ? 1 : 0);
    timeout =
        choice(
            "显示时长",
            new String[] {"手动关闭", "10 秒", "30 秒", "60 秒"},
            indexOf(times, prefs.getInt("timeout", 0)));
    TextView help = text("点按色块选色。长答案可上下滚动。", 12);
    help.setTextColor(muted);
    help.setPadding(0, dp(6), 0, dp(6));
    body.addView(help);
    body = card(stack);
    Spinner preset = choice("答案格式", new String[] {"当前自定义", "标准", "简洁", "学习笔记"}, 0);
    template = new EditText(this);
    template.setTextSize(14);
    template.setTextColor(ink);
    template.setText(prefs.getString("answerTemplate", AnswerFormatter.DEFAULT_TEMPLATE));
    template.setMinLines(3);
    template.setMaxLines(8);
    template.setContentDescription("答案模板");
    template.setGravity(Gravity.TOP);
    template.setBackground(rounded(canvas, 8));
    template.setPadding(dp(10), dp(8), dp(10), dp(8));
    body.addView(template, new LinearLayout.LayoutParams(-1, -2));
    TextView hints = text("可使用 {题目}、{答案}、{解析}、{模型名称}、{答案来源}。请保留 {答案}。", 12);
    hints.setTextColor(muted);
    hints.setPadding(0, dp(6), 0, dp(6));
    body.addView(hints);
    template.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int st, int c, int a) {}

          public void onTextChanged(CharSequence s, int st, int b, int n) {}

          public void afterTextChanged(Editable e) {
            updatePreview();
          }
        });
    preset.setOnItemSelectedListener(
        new AdapterView.OnItemSelectedListener() {
          public void onNothingSelected(AdapterView<?> p) {}

          public void onItemSelected(AdapterView<?> p, View v, int i, long id) {
            if (i == 1) template.setText(AnswerFormatter.DEFAULT_TEMPLATE);
            else if (i == 2) template.setText("{答案}");
            else if (i == 3) template.setText("题目：{题目}\n答案：{答案}\n解析：{解析}\n模型：{模型名称}\n来源：{答案来源}");
          }
        });
    LinearLayout actions = new LinearLayout(this);
    actions.setPadding(dp(16), dp(8), dp(16), dp(12));
    Button reset = new Button(this);
    reset.setText("恢复默认");
    reset.setTextColor(red);
    reset.setBackgroundColor(Color.TRANSPARENT);
    reset.setOnClickListener(
        v ->
            new android.app.AlertDialog.Builder(this)
                .setMessage("恢复答案显示的默认设置？")
                .setNegativeButton("取消", null)
                .setPositiveButton(
                    "恢复",
                    (d, w) -> {
                      prefs.edit().clear().apply();
                      store.resetAnswerDisplay();
                      build();
                    })
                .show());
    actions.addView(reset, new LinearLayout.LayoutParams(0, dp(48), 1));
    Button save = new Button(this);
    save.setText("保存设置");
    save.setTextColor(Color.WHITE);
    save.setBackground(rounded(0xffbc293b, 12));
    save.setOnClickListener(v -> save());
    actions.addView(save, new LinearLayout.LayoutParams(0, dp(48), 1.65f));
    root.addView(actions);
    setContentView(root);
    building = false;
    updatePreview();
  }

  private void showColorPicker(EditText target, String title, int fallback) {
    int initialColor = parseColor(target.getText().toString().trim(), fallback);
    float[] hsv = new float[3];
    Color.colorToHSV(initialColor, hsv);
    LinearLayout content = new LinearLayout(this);
    content.setOrientation(LinearLayout.VERTICAL);
    content.setPadding(dp(24), dp(8), dp(24), dp(8));
    TextView swatch = text("颜色预览", 16);
    swatch.setGravity(android.view.Gravity.CENTER);
    swatch.setPadding(dp(12), dp(20), dp(12), dp(20));
    content.addView(swatch);
    TextView value = text("", 14);
    content.addView(value);
    SeekBar[] bars = new SeekBar[3];
    String[] labels = {"色相", "饱和度", "亮度"};
    int[] limits = {360, 100, 100};
    for (int i = 0; i < bars.length; i++) {
      content.addView(text(labels[i], 14));
      bars[i] = new SeekBar(this);
      bars[i].setMax(limits[i]);
      bars[i].setProgress(Math.round(i == 0 ? hsv[i] : hsv[i] * 100));
      content.addView(bars[i]);
    }
    Runnable refresh =
        () -> {
          int c =
              Color.HSVToColor(
                  new float[] {
                    bars[0].getProgress(),
                    bars[1].getProgress() / 100f,
                    bars[2].getProgress() / 100f
                  });
          swatch.setBackgroundColor(c);
          swatch.setTextColor(
              (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) > 150
                  ? Color.BLACK
                  : Color.WHITE);
          value.setText(String.format(java.util.Locale.ROOT, "#%06X", c & 0xffffff));
        };
    for (SeekBar bar : bars)
      bar.setOnSeekBarChangeListener(
          new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int p, boolean user) {
              refresh.run();
            }

            public void onStartTrackingTouch(SeekBar b) {}

            public void onStopTrackingTouch(SeekBar b) {}
          });
    refresh.run();
    swatch.setBackgroundColor(initialColor);
    swatch.setTextColor(
        (0.299 * Color.red(initialColor)
                    + 0.587 * Color.green(initialColor)
                    + 0.114 * Color.blue(initialColor))
                > 150
            ? Color.BLACK
            : Color.WHITE);
    value.setText(String.format(java.util.Locale.ROOT, "#%06X", initialColor & 0xffffff));
    new android.app.AlertDialog.Builder(this)
        .setTitle(title)
        .setView(content)
        .setNegativeButton("取消", null)
        .setPositiveButton("确定", (dialog, which) -> target.setText(value.getText()))
        .show();
  }

  private int indexOf(int[] a, int n) {
    for (int i = 0; i < a.length; i++) if (a[i] == n) return i;
    return 0;
  }

  private static int parseColor(String value, int fallback) {
    try {
      if (!value.matches("#[0-9a-fA-F]{6}")) return fallback;
      return Color.parseColor(value);
    } catch (Exception e) {
      return fallback;
    }
  }

  // 这里只填入旧版的显示选项，点保存才生效。复制仍由用户自己选择。
  private void restorePrevious() {
    building = true;
    toolbar.setChecked(true);
    showQuestion.setChecked(prefs.getBoolean("question", false));
    showModel.setChecked(prefs.getBoolean("model", true));
    showSource.setChecked(prefs.getBoolean("source", true));
    showAnalysis.setChecked(prefs.getBoolean("analysis", true));
    transparent.setChecked(false);
    opacity.setProgress(90);
    font.setProgress(4);
    width.setProgress(40);
    spacing.setProgress(15);
    columns.setSelection(prefs.getBoolean("columns", false) ? 1 : 0);
    template.setText(prefs.getString("template", AnswerFormatter.DEFAULT_TEMPLATE));
    building = false;
    updatePreview();
  }

  private void updatePreview() {
    if (building || template == null) return;
    backgroundOptions.setVisibility(transparent.isChecked() ? View.GONE : View.VISIBLE);
    copyOptions.setVisibility(copy.isChecked() ? View.VISIBLE : View.GONE);
    String sample = "【题库答案】\n{\"answer\":\"AC\",\"analysis\":\"地球和火星都是行星。\"}";
    String value =
        AnswerFormatter.render(
            template.getText().toString(),
            "以下哪些是行星？",
            "本地题库",
            sample,
            showQuestion.isChecked(),
            showModel.isChecked(),
            showSource.isChecked(),
            showAnalysis.isChecked());
    boolean concise = !toolbar.isChecked() && "AC".equals(value);
    preview.setText(
        toolbar.isChecked()
            ? "答案 · 拖动    " + (copy.isChecked() ? "复制    " : "") + "⚙    ×\n" + value
            : value);
    preview.setTypeface(Typeface.DEFAULT, concise ? Typeface.BOLD : Typeface.NORMAL);
    preview.setGravity(concise ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
    android.view.ViewGroup.LayoutParams lp = preview.getLayoutParams();
    int screen = getResources().getDisplayMetrics().widthPixels;
    int desired =
        toolbar.isChecked()
            ? Math.min(
                screen - dp(64), Math.max(dp(210), screen * (width.getProgress() + 40) / 100))
            : -2;
    if (lp.width != desired) {
      lp.width = desired;
      preview.setLayoutParams(lp);
    }
    preview.setTextSize(font.getProgress() + 10);
    preview.setLineSpacing(0, (spacing.getProgress() + 100) / 100f);
    preview.setTextColor(parseColor(color.getText().toString().trim(), 0xffd4af37));
    preview.setAlpha(store.intSetting("answerAlpha", 100) / 100f);
    applyShadow(preview);
    int bg = parseColor(background.getText().toString().trim(), 0xff181818);
    preview.setBackground(
        rounded(
            transparent.isChecked() ? Color.TRANSPARENT : withOpacity(bg, opacity.getProgress()),
            8));
  }

  private void notifyOverlay() {
    if (OverlayService.isRunning()) {
      Intent i = new Intent(this, OverlayService.class);
      i.setAction(OverlayService.ACTION_REFORMAT_ANSWER);
      startService(i);
    }
  }

  private void save() {
    String bg = background.getText().toString().trim(), fg = color.getText().toString().trim();
    if (!fg.matches("#[0-9a-fA-F]{6}")
        || (!transparent.isChecked() && !bg.matches("#[0-9a-fA-F]{6}"))) {
      Toast.makeText(this, "颜色请填写 # 加 6 位十六进制字符", Toast.LENGTH_LONG).show();
      return;
    }
    if (!bg.matches("#[0-9a-fA-F]{6}")) bg = "#181818";
    String format = template.getText().toString();
    if (!format.contains("{答案}") || format.length() > 4000) {
      Toast.makeText(this, "模板必须包含 {答案} 且不能超过 4000 字", Toast.LENGTH_LONG).show();
      return;
    }
    prefs
        .edit()
        .putBoolean("showToolbar", toolbar.isChecked())
        .putBoolean("showQuestion", showQuestion.isChecked())
        .putBoolean("showModel", showModel.isChecked())
        .putBoolean("showAnalysis", showAnalysis.isChecked())
        .putBoolean("showSource", showSource.isChecked())
        .putBoolean("showColumns", columns.getSelectedItemPosition() == 1)
        .putBoolean("copyOnlyAnswer", copyChoice.getSelectedItemPosition() == 0)
        .putString("answerTemplate", format)
        .putBoolean(TRANSPARENT, transparent.isChecked())
        .putBoolean(COPY_ON_TAP, copy.isChecked())
        .putInt("width", width.getProgress() + 40)
        .putInt("font", font.getProgress() + 10)
        .putInt("spacing", spacing.getProgress() + 100)
        .putString("background", bg)
        .putString("color", fg)
        .putInt("opacity", opacity.getProgress())
        .putInt("timeout", times[timeout.getSelectedItemPosition()])
        .apply();
    store.set("answerTextColor", fg);
    Toast.makeText(this, "答案显示设置已保存", Toast.LENGTH_SHORT).show();
    finish();
  }
}
