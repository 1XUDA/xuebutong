package com.xuebutong.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import com.xuebutong.app.accessibility.QuestionAccessibilityService;
import com.xuebutong.app.data.AppStore;
import com.xuebutong.app.data.Providers;
import com.xuebutong.app.overlay.OverlayService;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class MainActivity extends Activity {
  int BACKGROUND = Color.rgb(248, 248, 248);
  int SURFACE = Color.WHITE;
  int INK = Color.rgb(35, 35, 38);
  int MUTED = Color.rgb(107, 108, 112);
  int LINE = Color.rgb(232, 232, 234);
  int BLUE = Color.rgb(38, 111, 224);
  int ORANGE = Color.rgb(220, 119, 36);
  int GREEN = Color.rgb(24, 132, 88);
  int RED = Color.rgb(188, 41, 44);

  final ExecutorService executor = Executors.newCachedThreadPool();
  AppStore store;
  private TextView startLabel, statusText, statusTitle;
  private LinearLayout startButton;

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    if ((getResources().getConfiguration().uiMode & 48) == 32)
      setTheme(android.R.style.Theme_Material_NoActionBar);
    super.onCreate(savedInstanceState);
    dark = (getResources().getConfiguration().uiMode & 48) == 32;
    if (dark) {
      BACKGROUND = 0xff141519;
      SURFACE = 0xff212228;
      INK = 0xfff7f7fc;
      MUTED = 0xffb0b2bd;
      LINE = 0xff34353c;
      RED = 0xffff8585;
      GREEN = 0xff8bdab4;
      ORANGE = 0xffffbe7f;
    } else {
      BACKGROUND = 0xfff8f8fa;
      INK = 0xff242330;
      RED = 0xffbe2535;
    }
    getWindow().setStatusBarColor(BACKGROUND);
    getWindow().setNavigationBarColor(BACKGROUND);
    getWindow()
        .getDecorView()
        .setSystemUiVisibility(
            dark
                ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
    store = new AppStore(this);
    setContentView(buildMainScreen());
    refreshStatus();
    if (BuildConfig.BUILD_TYPE.equals("release"))
      com.xuebutong.app.update.UpdateManager.check(this, false, null);
    android.content.SharedPreferences cap = getSharedPreferences("question_capture", 0);
    if ("screen"
        .equals(cap.getString("mode", cap.getBoolean("screen", false) ? "screen" : "learning"))) {
      cap.edit().putString("mode", "learning").remove("screen").apply();
      toast("已切换至学习通搜题。如需读取图片，请选择截图搜题。");
    }
  }

  @Override
  protected void onResume() {
    super.onResume();
    refreshStatus();
  }

  @Override
  protected void onDestroy() {
    if (windowGuide != null) windowGuide.dismiss();
    executor.shutdownNow();
    super.onDestroy();
  }

  TextView learningOption, shotOption, captureHint, modelBadge, bankBadge, historyBadge;
  boolean dark;

  private String captureMode() {
    return AppStore.captureMode(this);
  }

  private boolean screenshot() {
    return "shot".equals(captureMode());
  }

  private String route() {
    return store.stringSetting("route", "single");
  }

  private boolean localOnly() {
    return route().equals("local") || store.enabledModelCount() == 0;
  }

  private void chooseCaptureMode(String mode) {
    if (mode.equals(captureMode())) return;
    if (OverlayService.isRunning()) stopService(new Intent(this, OverlayService.class));
    getSharedPreferences("question_capture", MODE_PRIVATE)
        .edit()
        .putString("mode", mode)
        .remove("screen")
        .apply();
    updateCaptureModes();
    startButton.postDelayed(this::refreshStartButton, 300);
  }

  void updateCaptureModes() {
    styleMode(learningOption, !screenshot());
    styleMode(shotOption, screenshot());
    JSONArray configs = store.models();
    JSONObject vision = Providers.vision(configs);
    boolean shot = screenshot();
    boolean local = shot ? (localOnly() || vision == null) : localOnly();
    boolean area = store.boolSetting("select_area", true);
    if (shot) {
      captureHint.setText(
          (area ? "轻触悬浮球后拖动框选题目。" : "将使用整张屏幕截图。")
              + (local ? "仅在本机识字查库。" : "查库未命中时发送至 " + vision.optString("name") + "。"));
    } else {
      captureHint.setText(
          "轻触悬浮球后识别整屏文字，"
              + (local ? "仅在本机识字查库。" : "交给模型整理成当前题目后作答。"));
    }
    String strategy =
        local
            ? "仅本地题库"
            : shot
                ? "视觉模型"
                : route().equals("parallel")
                    ? "多模型对比"
                    : route().equals("fallback") ? "主备切换" : "单模型";
    if (!com.xuebutong.app.bank.BankStore.enabled(this) && !local) {
      if (shot)
        captureHint.setText(
            (area ? "框选题目后发送图片至 " : "整屏截图会发送至 ") + vision.optString("name") + "。");
      else captureHint.setText("整屏文字会发送至所选模型整理成题目并作答。");
    }
    captureHint.setVisibility(captureHint.length() == 0 ? View.GONE : View.VISIBLE);
    statusText.setText(strategy + "  ·  点此调整");
    modelBadge.setText(
        store.locked()
            ? "密钥不可读"
            : store.enabledModelCount() == 0 ? "去配置" : store.enabledModelCount() + " 个已启用");
    historyBadge.setText(
        store.boolSetting("save_history", true) ? store.history().length() + " 条" : "已暂停");
  }

  private void styleMode(TextView t, boolean on) {
    t.setSelected(on);
    t.setTextColor(on ? RED : INK);
    for (android.graphics.drawable.Drawable d : t.getCompoundDrawables())
      if (d != null) d.setTint(on ? RED : MUTED);
    t.setBackground(
        roundRect(on ? (dark ? 0xff3a242c : 0xfffff4f1) : SURFACE, 16, on ? RED : LINE, 1));
  }

  private TextView mode(String title, int iconId, String mode) {
    TextView t = centeredBold(title, 16, INK);
    t.setPadding(dp(6), dp(18), dp(6), dp(18));
    android.graphics.drawable.Drawable ic = getDrawable(iconId).mutate();
    ic.setBounds(0, 0, dp(25), dp(25));
    t.setCompoundDrawables(null, ic, null, null);
    t.setCompoundDrawablePadding(dp(7));
    t.setOnClickListener(v -> chooseCaptureMode(mode));
    return t;
  }

  private void section(LinearLayout parent, String label, String more, Runnable action) {
    LinearLayout row = horizontal();
    row.setGravity(Gravity.CENTER_VERTICAL);
    TextView title = text(label, 17, INK);
    title.setTypeface(null, Typeface.BOLD);
    row.addView(title, weighted());
    TextView link = text(more, 13, MUTED);
    link.setPadding(dp(10), dp(13), 0, dp(13));
    link.setOnClickListener(v -> action.run());
    row.addView(link);
    parent.addView(row, margins(matchWrap(), 0, dp(8), 0, dp(2)));
  }

  private TextView shortcut(
      LinearLayout parent, int iconId, String title, int tint, Runnable action) {
    LinearLayout row = horizontal();
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setMinimumHeight(dp(60));
    row.setPadding(dp(15), dp(9), dp(15), dp(9));
    ImageView icon = iconImage(iconId, tint);
    icon.setPadding(dp(7), dp(7), dp(7), dp(7));
    icon.setBackground(roundRect((tint & 0xffffff) | 0x17000000, 11));
    row.addView(icon, new LinearLayout.LayoutParams(dp(36), dp(36)));
    TextView label = text(title, 15, INK);
    label.setTypeface(null, Typeface.BOLD);
    row.addView(label, margins(weighted(), dp(12), 0, 0, 0));
    TextView hint = text("", 13, MUTED);
    row.addView(hint);
    row.addView(text("  ›", 20, MUTED));
    row.setOnClickListener(v -> action.run());
    parent.addView(row, matchWrap());
    return hint;
  }

  private View buildMainScreen() {
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.setBackgroundColor(BACKGROUND);
    LinearLayout root = vertical();
    root.setPadding(dp(20), dp(8), dp(20), dp(24));
    scroll.addView(root);
    LinearLayout bar = horizontal();
    bar.setGravity(Gravity.CENTER_VERTICAL);
    ImageView logo = iconImage(R.drawable.book_mark, 0);
    logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
    bar.addView(logo, new LinearLayout.LayoutParams(dp(36), dp(36)));
    TextView name = text("学不通", 22, INK);
    name.setTypeface(null, Typeface.BOLD);
    bar.addView(name, margins(wrapWrap(), dp(7), 0, dp(8), 0));
    TextView version =
        centered(
            BuildConfig.VERSION_NAME + (BuildConfig.BUILD_TYPE.equals("preview") ? "  测试版" : ""),
            11,
            RED);
    version.setPadding(dp(8), dp(4), dp(8), dp(4));
    version.setBackground(roundRect(dark ? 0xff382529 : 0xffffe9e6, 8));
    bar.addView(version);
    bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
    ImageButton config = iconButton(R.drawable.ui_settings, INK, "应用设置");
    config.setOnClickListener(v -> showHomeMenu());
    bar.addView(config, dp(46), dp(48));
    root.addView(bar, margins(matchWrap(), 0, 0, 0, dp(16)));

    LinearLayout hero = vertical();
    hero.setPadding(dp(19), dp(8), dp(19), dp(18));
    android.graphics.drawable.GradientDrawable bg =
        new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            dark ? new int[] {0xff32252b, 0xff26252c} : new int[] {0xffffe7df, 0xfffff2e3});
    bg.setCornerRadius(dp(24));
    hero.setBackground(bg);
    LinearLayout upper = horizontal();
    upper.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout copy = vertical();
    statusTitle = text("", 23, INK);
    statusTitle.setTypeface(null, Typeface.BOLD);
    statusText = text("", 13, dark ? 0xffffb7af : 0xff8b4b42);
    statusText.setPadding(0, dp(8), 0, dp(6));
    copy.addView(statusTitle);
    copy.addView(statusText);
    upper.addView(copy, new LinearLayout.LayoutParams(0, -2, 1.32f));
    ImageView book = iconImage(R.drawable.study_hero, 0);
    book.setScaleType(ImageView.ScaleType.FIT_CENTER);
    upper.addView(book, new LinearLayout.LayoutParams(0, dp(114), 1));
    upper.setOnClickListener(v -> routing());
    hero.addView(upper, matchWrap());
    startButton = horizontal();
    startButton.setGravity(Gravity.CENTER);
    startButton.addView(
        iconImage(R.drawable.ui_scan, Color.WHITE), new LinearLayout.LayoutParams(dp(30), dp(28)));
    startLabel = centeredBold("启动搜题", 18, Color.WHITE);
    startButton.addView(startLabel, margins(wrapWrap(), dp(8), 0, 0, 0));
    startButton.setOnClickListener(v -> toggleSearchService());
    hero.addView(startButton, new LinearLayout.LayoutParams(-1, dp(52)));
    root.addView(hero, matchWrap());
    section(root, "搜题方式", "搜题策略  ›", this::routing);
    LinearLayout modes = horizontal();
    learningOption = mode("学习通搜题", R.drawable.ui_text, "learning");
    shotOption = mode("截图搜题", R.drawable.ui_image, "shot");
    modes.addView(learningOption, margins(weighted(), 0, 0, dp(6), 0));
    modes.addView(shotOption, margins(weighted(), dp(6), 0, 0, 0));
    root.addView(modes, matchWrap());
    captureHint = text("", 13, MUTED);
    captureHint.setLineSpacing(dp(3), 1);
    root.addView(captureHint, margins(matchWrap(), dp(2), dp(10), dp(2), 0));
    section(root, "学习工具", "悬浮外观  ›", this::showAppearance);
    LinearLayout panel = vertical();
    panel.setBackground(roundRect(SURFACE, 19, LINE, 1));
    root.addView(panel, matchWrap());
    shortcut(
            panel,
            R.drawable.ui_text,
            "应用内搜题",
            RED,
            () -> startActivity(new Intent(this, StudyActivity.class)))
        .setText("输入文字 / 选图");
    panel.addView(divider(), margins(dividerParams(), dp(62), 0, dp(16), 0));
    windowBadge =
        shortcut(
            panel,
            R.drawable.ui_scan,
            "悬浮窗设置",
            dark ? 0xffffb889 : 0xffa75018,
            this::showWindowGuide);
    panel.addView(divider(), margins(dividerParams(), dp(62), 0, dp(16), 0));
    bankBadge =
        shortcut(
            panel,
            R.drawable.ui_doc,
            "本地题库",
            RED,
            () -> startActivity(new Intent(this, com.xuebutong.app.bank.BankActivity.class)));
    panel.addView(divider(), margins(dividerParams(), dp(62), 0, dp(16), 0));
    modelBadge =
        shortcut(
            panel,
            R.drawable.ui_layers,
            "模型与 API",
            dark ? 0xff9bbbff : 0xff466ac6,
            this::showModelManager);
    panel.addView(divider(), margins(dividerParams(), dp(62), 0, dp(16), 0));
    historyBadge =
        shortcut(
            panel, R.drawable.ui_clock, "搜题记录", dark ? 0xff81d4bc : 0xff177d70, this::showHistory);
    TextView hint = centered("本地题库可离线使用  ·  模型服务可能收费", 12, MUTED);
    root.addView(hint, margins(matchWrap(), 0, dp(19), 0, 0));
    return scroll;
  }

  private TextView windowBadge;
  private WindowGuide windowGuide;

  GuideState guideState() {
    return new GuideState(
        Settings.canDrawOverlays(this),
        QuestionAccessibilityService.isEnabled(this),
        QuestionAccessibilityService.isConnected(),
        store.boolSetting("overlay_repair", true),
        OverlayService.isRunning(),
        screenshot(),
        Build.VERSION.SDK_INT >= 26);
  }

  // 增强模式连上无障碍后使用无障碍悬浮窗，不再依赖普通悬浮窗权限。
  private boolean enhancedOverlayReady() {
    return Build.VERSION.SDK_INT >= 26
        && store.boolSetting("overlay_repair", true)
        && QuestionAccessibilityService.isConnected();
  }

  private void refreshWindowGuide() {
    if (windowBadge != null) windowBadge.setText(guideState().badge());
    if (windowGuide != null && windowGuide.isShowing()) windowGuide.refresh();
  }

  private void showWindowGuide() {
    if (windowGuide != null && windowGuide.isShowing()) return;
    windowGuide =
        new WindowGuide(
            this, this::toggleSearchService, this::openAccessibilitySettings, this::showAppearance);
    windowGuide.setOnDismissListener(
        d -> {
          windowGuide = null;
          refreshWindowGuide();
        });
    windowGuide.show();
  }

  private void showHomeMenu() {
    String[] items = {"搜题策略与主模型", "模型与 API", "搜题指令", "悬浮球外观", "答案显示设置", "隐私与历史", "软件更新", "本机诊断"};
    new AlertDialog.Builder(this)
        .setTitle("应用设置")
        .setItems(
            items,
            (d, i) -> {
              switch (i) {
                case 0:
                  routing();
                  break;
                case 1:
                  showModelManager();
                  break;
                case 2:
                  showPromptEditor();
                  break;
                case 3:
                  showAppearance();
                  break;
                case 4:
                  startActivity(
                      new Intent(this, com.xuebutong.app.answer.AnswerSettingsActivity.class));
                  break;
                case 5:
                  privacy();
                  break;
                case 6:
                  startActivity(new Intent(this, com.xuebutong.app.update.UpdateActivity.class));
                  break;
                case 7:
                  String report =
                      "学不通 "
                          + BuildConfig.VERSION_NAME
                          + " · Android "
                          + Build.VERSION.RELEASE
                          + "\n\n"
                          + OverlayService.diagnostics(this)
                          + "\n"
                          + "\n最近一次搜题  "
                          + store.stringSetting("diagnostics", "暂无")
                          + "\n策略  "
                          + route()
                          + "\n已启用模型  "
                          + store.enabledModelCount();
                  new AlertDialog.Builder(this)
                      .setTitle("本机诊断")
                      .setMessage(report)
                      .setNegativeButton("关闭", null)
                      .setPositiveButton("复制摘要", (x, y) -> copyText("诊断摘要", report))
                      .show();
                  break;
              }
            })
        .show();
  }

  private void privacy() {
    boolean[] checked = {
      store.boolSetting("select_area", true), store.boolSetting("save_history", true)
    };
    new AlertDialog.Builder(this)
        .setTitle("隐私与历史")
        .setMultiChoiceItems(
            new String[] {"截图时先框选（关闭后使用整屏）", "保存本机搜题记录"}, checked, (d, i, on) -> checked[i] = on)
        .setPositiveButton(
            "保存",
            (d, w) -> {
              if (!checked[0] && store.boolSetting("select_area", true)) resetConsent();
              store.setFlag("select_area", checked[0]);
              store.setFlag("save_history", checked[1]);
              refreshStatus();
            })
        .setNegativeButton("取消", null)
        .setNeutralButton(
            "记录上限",
            (d, w) ->
                new AlertDialog.Builder(this)
                    .setTitle("保留最近的记录（优先保留收藏和错题）")
                    .setItems(
                        new String[] {"50 条", "100 条", "200 条"},
                        (x, i) -> store.set("history_limit", new String[] {"50", "100", "200"}[i]))
                    .show())
        .show();
  }

  void resetConsent() {
    store.setFlag("ok_learning_full_page", false);
    store.setFlag("ok_learning_ocr", false);
    store.setFlag("ok_shot", false);
    if (OverlayService.isRunning()) stopService(new Intent(this, OverlayService.class));
  }

  private void routing() {
    String[] keys = {"local", "single", "fallback", "parallel"};
    String[] labels = {
      "仅本地题库 · 两种模式均不发送题面", "单模型 · 只使用主模型答题", "主备切换 · 失败后尝试其他已启用模型", "并行对比 · 向所有已启用文字模型发送题目"
    };
    new AlertDialog.Builder(this)
        .setTitle("搜题策略")
        .setSingleChoiceItems(
            labels,
            java.util.Arrays.asList(keys).indexOf(route()),
            (d, i) -> {
              if (!route().equals(keys[i])) resetConsent();
              store.set("route", keys[i]);
              refreshStatus();
              d.dismiss();
            })
        .setNeutralButton("选择主模型", (d, w) -> choosePrimary())
        .setNegativeButton("关闭", null)
        .setPositiveButton("截图与隐私", (d, w) -> privacy())
        .show();
  }

  private void choosePrimary() {
    JSONArray all = store.models();
    List<String> ids = new ArrayList<>(), names = new ArrayList<>();
    for (int i = 0; i < all.length(); i++) {
      JSONObject m = all.optJSONObject(i);
      if (!AppStore.isModelReady(m)) continue;
      ids.add(m.optString("id"));
      names.add(m.optString("name") + " · " + m.optString("model"));
    }
    if (ids.isEmpty()) {
      showModelManager();
      return;
    }
    new AlertDialog.Builder(this)
        .setTitle("文字主模型")
        .setSingleChoiceItems(
            names.toArray(new String[0]),
            Math.max(0, ids.indexOf(store.stringSetting("primary", ""))),
            (d, i) -> {
              store.set("primary", ids.get(i));
              resetConsent();
              refreshStatus();
              d.dismiss();
            })
        .show();
  }

  private final ModelPanel modelPanel = new ModelPanel(this);

  private void showModelManager() {
    modelPanel.showModelManager();
  }

  private void showPromptEditor() {
    EditText prompt = input("留空则不发送系统消息", false);
    prompt.setText(store.prompt());
    prompt.setGravity(Gravity.TOP | Gravity.START);
    prompt.setMinLines(7);
    new AlertDialog.Builder(this)
        .setTitle("搜题指令（System Prompt）")
        .setMessage("发给AI的角色和回答要求")
        .setView(wrapDialogInput(prompt))
        .setNeutralButton(
            "恢复默认",
            (d, w) -> {
              store.savePrompt(AppStore.DEFAULT_PROMPT);
              toast("已恢复默认");
            })
        .setNegativeButton("取消", null)
        .setPositiveButton(
            "保存",
            (d, w) -> {
              store.savePrompt(prompt.getText().toString().trim());
              toast("搜题指令已保存");
            })
        .show();
  }

  private void showAppearance() {
    LinearLayout layout = vertical();
    layout.setPadding(dp(20), 0, dp(20), dp(8));
    SeekBar floatSize = seek(store.intSetting("floatSize", 28) - 20, 40);
    ColorControl floatColor =
        new ColorControl(
            "悬浮球颜色与透明度",
            store.stringSetting("floatColor", "#D4AF37"),
            store.intSetting("floatAlpha", 100));
    ColorControl answerColor =
        new ColorControl(
            "答案文字颜色与透明度",
            store.stringSetting("answerTextColor", "#D4AF37"),
            store.intSetting("answerAlpha", 100));
    SeekBar floatTransparency = seek(100 - floatColor.opacity, 100);
    SeekBar answerTransparency = seek(100 - answerColor.opacity, 100);
    TextView floatTransparencyLabel = text("", 12, MUTED);
    TextView answerTransparencyLabel = text("", 12, MUTED);
    bindTransparency(floatTransparency, floatTransparencyLabel, floatColor);
    bindTransparency(answerTransparency, answerTransparencyLabel, answerColor);
    floatColor.root.setOnClickListener(
        view ->
            showColorPicker(
                "自定义悬浮球颜色",
                floatColor.color,
                floatColor.opacity,
                selection -> {
                  floatColor.setSelection(selection);
                  floatTransparency.setProgress(100 - selection.opacity);
                }));
    answerColor.root.setOnClickListener(
        view ->
            showColorPicker(
                "自定义答案显示颜色",
                answerColor.color,
                answerColor.opacity,
                selection -> {
                  answerColor.setSelection(selection);
                  answerTransparency.setProgress(100 - selection.opacity);
                }));
    EditText duration = input("震动时长(ms)", false);
    duration.setInputType(InputType.TYPE_CLASS_NUMBER);
    duration.setText(String.valueOf(store.intSetting("vibrationDuration", 30)));
    CheckBox vibration = new CheckBox(this);
    vibration.setText("开启震动反馈");
    vibration.setChecked(store.boolSetting("vibrationEnabled", true));
    layout.addView(floatColor.root, margins(matchWrap(), 0, dp(8), 0, 0));
    layout.addView(floatTransparencyLabel, margins(matchWrap(), 0, dp(6), 0, 0));
    layout.addView(floatTransparency, matchWrap());
    addSetting(layout, "悬浮球大小（20-60dp）", floatSize);
    layout.addView(answerColor.root, margins(matchWrap(), 0, dp(8), 0, 0));
    layout.addView(answerTransparencyLabel, margins(matchWrap(), 0, dp(6), 0, 0));
    layout.addView(answerTransparency, matchWrap());
    layout.addView(vibration, margins(matchWrap(), 0, dp(10), 0, 0));
    layout.addView(duration, margins(matchWrap(), 0, dp(8), 0, 0));
    Button answerSettings = transparentButton("答案显示设置  ›", RED);
    answerSettings.setTextSize(14);
    layout.addView(answerSettings, 0, matchWrap());
    ScrollView appearanceScroll = new ScrollView(this);
    appearanceScroll.addView(layout);
    AlertDialog appearanceDialog =
        new AlertDialog.Builder(this)
            .setTitle("悬浮外观")
            .setView(appearanceScroll)
            .setNegativeButton("取消", null)
            .setNeutralButton(
                "恢复默认",
                (d, w) -> {
                  store.saveAppearance(100, "#D4AF37", 28, 100, "#D4AF37", 30, true);
                  getSharedPreferences(
                          com.xuebutong.app.answer.AnswerSettingsActivity.PREFS, MODE_PRIVATE)
                      .edit()
                      .putString("color", "#D4AF37")
                      .apply();
                  applyOverlayAppearance();
                  toast("已恢复默认外观");
                })
            .setPositiveButton(
                "保存并应用",
                (d, w) -> {
                  int ms;
                  try {
                    ms = Integer.parseInt(duration.getText().toString());
                  } catch (Exception e) {
                    ms = 30;
                  }
                  store.saveAppearance(
                      floatColor.opacity,
                      floatColor.color,
                      floatSize.getProgress() + 20,
                      answerColor.opacity,
                      answerColor.color,
                      ms,
                      vibration.isChecked());
                  getSharedPreferences(
                          com.xuebutong.app.answer.AnswerSettingsActivity.PREFS, MODE_PRIVATE)
                      .edit()
                      .putString("color", answerColor.color)
                      .apply();
                  applyOverlayAppearance();
                  toast("外观设置已保存");
                })
            .show();
    answerSettings.setOnClickListener(
        v -> {
          appearanceDialog.dismiss();
          startActivity(new Intent(this, com.xuebutong.app.answer.AnswerSettingsActivity.class));
        });
  }

  private void bindTransparency(SeekBar seekBar, TextView label, ColorControl control) {
    Runnable update =
        () -> {
          int transparency = seekBar.getProgress();
          label.setText("透明度  " + transparency + "%");
          control.setOpacity(100 - transparency);
        };
    seekBar.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          @Override
          public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
            update.run();
          }

          @Override
          public void onStartTrackingTouch(SeekBar bar) {}

          @Override
          public void onStopTrackingTouch(SeekBar bar) {}
        });
    update.run();
  }

  private void showColorPicker(
      String title, String initial, int initialOpacity, ColorSelectionHandler callback) {
    String[] names =
        new String[] {
          "白色（透明）", "金色", "纯白", "黑色", "红色", "橙色", "黄色", "翠绿", "青色", "天蓝", "紫色", "粉红", "灰色"
        };
    String[] colors =
        new String[] {
          "#FFFFFF", "#D4AF37", "#FFFFFF", "#000000", "#F44336", "#FF9800", "#FFEB3B", "#4CAF50",
          "#00BCD4", "#2196F3", "#9C27B0", "#E91E63", "#9E9E9E"
        };
    int[] opacities = new int[] {0, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100};

    LinearLayout grid = vertical();
    grid.setPadding(dp(14), dp(4), dp(14), dp(8));
    AlertDialog[] holder = new AlertDialog[1];
    String normalized = normalizeHexColor(initial, "#D4AF37");
    for (int i = 0; i < names.length; i += 2) {
      LinearLayout row = horizontal();
      for (int j = i; j < Math.min(i + 2, names.length); j++) {
        int index = j;
        boolean selected = opacities[j] == initialOpacity && colors[j].equalsIgnoreCase(normalized);
        row.addView(
            colorChoice(
                names[j],
                colors[j],
                opacities[j],
                selected,
                () -> {
                  callback.accept(new ColorSelection(colors[index], opacities[index]));
                  if (holder[0] != null) holder[0].dismiss();
                }),
            margins(weighted(), dp(3), dp(3), dp(3), dp(3)));
      }
      if (row.getChildCount() == 1) row.addView(new View(this), weighted());
      grid.addView(row, matchWrap());
    }
    ScrollView scroll = new ScrollView(this);
    scroll.addView(grid);
    holder[0] =
        new AlertDialog.Builder(this)
            .setTitle(title)
            .setView(scroll)
            .setNegativeButton("取消", null)
            .create();
    holder[0].show();
  }

  private View colorChoice(
      String name, String color, int opacity, boolean selected, Runnable onClick) {
    LinearLayout tile = horizontal();
    tile.setGravity(Gravity.CENTER_VERTICAL);
    tile.setPadding(dp(10), dp(9), dp(10), dp(9));
    tile.setBackground(
        roundRect(Color.WHITE, 4, selected ? BLUE : Color.rgb(220, 220, 220), selected ? 2 : 1));
    View swatch = new View(this);
    int parsed = Color.parseColor(color);
    int display =
        opacity == 0
            ? Color.WHITE
            : Color.argb(
                Math.round(opacity * 2.55f),
                Color.red(parsed),
                Color.green(parsed),
                Color.blue(parsed));
    swatch.setBackground(roundRect(display, 4, Color.rgb(185, 185, 185), 1));
    LinearLayout.LayoutParams swatchParams = new LinearLayout.LayoutParams(dp(30), dp(30));
    swatchParams.rightMargin = dp(9);
    tile.addView(swatch, swatchParams);
    tile.addView(text(name, 12, Color.rgb(45, 45, 45)), weighted());
    tile.setOnClickListener(view -> onClick.run());
    tile.setContentDescription(name);
    return tile;
  }

  private void applyOverlayAppearance() {
    if (!OverlayService.isRunning()) return;
    Intent reload = new Intent(this, OverlayService.class);
    reload.setAction(OverlayService.ACTION_RELOAD_APPEARANCE);
    startService(reload);
  }

  private void showHistory() {
    new HistoryPanel(this).showHistory();
  }

  void copyText(String label, String value) {
    ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
    if (clipboard == null) return;
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value));
    toast("已复制" + label);
  }

  private void toggleSearchService() {
    if (OverlayService.isRunning()) {
      stopService(new Intent(this, OverlayService.class));
      startButton.postDelayed(this::refreshStartButton, 200);
      return;
    }
    String consent = screenshot() ? "ok_shot" : "ok_learning_ocr";
    if (!store.boolSetting(consent, false)) {
      String what =
          screenshot()
              ? (store.boolSetting("select_area", true)
                  ? "点击悬浮球后请拖动框选，只有选区用于识别。"
                  : "您已选择整屏，通知和私人信息也可能出现在截图中。")
              : "点击悬浮球后会截取当前屏幕并识别整屏文字，包括通知和页面上的其他内容。识别出的文字会交给所选模型整理成当前题目后作答。";
      StringBuilder destinations = new StringBuilder();
      JSONArray enabled = store.models();
      if (screenshot()) {
        JSONObject vision = Providers.vision(enabled);
        if (vision != null)
          destinations
              .append(vision.optString("name"))
              .append(" · ")
              .append(ModelPanel.origin(vision.optString("apiUrl")));
      } else {
        for (int i = 0; i < enabled.length(); i++) {
          JSONObject m = enabled.optJSONObject(i);
          if (!AppStore.isModelReady(m)) continue;
          if (destinations.length() > 0) destinations.append("、");
          destinations
              .append(m.optString("name"))
              .append(" · ")
              .append(ModelPanel.origin(m.optString("apiUrl")));
        }
      }
      String network =
          localOnly() || destinations.length() == 0
              ? (screenshot() ? "仅在本机查题，不发送题面。" : "仅在本机识字查库，不发送屏幕文字。")
              : (screenshot()
                      ? "截图可能发送至所选模型。"
                      : "每次联网搜题都会把整屏识别出的文字发给 AI 整理题目并作答，包括与题目无关的内容。")
                  + "服务商可能收费。\n已配置的接收方\n"
                  + destinations;
      new AlertDialog.Builder(this)
          .setTitle(screenshot() ? "屏幕共享与图片使用" : "整屏识字与文字使用")
          .setMessage(what + "\n\n" + network + "\n\n可随时停止搜题，或在搜题策略中切换到仅本地。")
          .setNegativeButton("暂不开启", null)
          .setPositiveButton(
              "同意并继续",
              (d, w) -> {
                store.setFlag(consent, true);
                toggleSearchService();
              })
          .show();
      return;
    }
    if (!screenshot() && !QuestionAccessibilityService.isConnected()) {
      if (QuestionAccessibilityService.isEnabled(this)) {
        toast("无障碍已开启但尚未连接，请在悬浮窗设置中检查状态");
        showWindowGuide();
        return;
      }
      toast("请开启「" + getString(R.string.accessibility_label) + "」");
      openAccessibilitySettings();
      return;
    }
    if (!Settings.canDrawOverlays(this) && !enhancedOverlayReady()) {
      toast("请先授予悬浮窗权限或开启无障碍增强模式");
      startActivity(
          new Intent(
              Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
      return;
    }
    if (screenshot()) {
      android.media.projection.MediaProjectionManager mgr =
          getSystemService(android.media.projection.MediaProjectionManager.class);
      Intent request =
          Build.VERSION.SDK_INT >= 34
              ? mgr.createScreenCaptureIntent(
                  android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay())
              : mgr.createScreenCaptureIntent();
      startActivityForResult(request, 7102);
    } else launchOverlay(null);
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request != 7102 || !screenshot()) return;
    if (result == RESULT_OK
        && data != null
        && (Settings.canDrawOverlays(this) || enhancedOverlayReady())) launchOverlay(data);
    else captureHint.setText("已取消屏幕共享，可重新启动截图搜题。");
  }

  private void launchOverlay(Intent grant) {
    Intent overlay = new Intent(this, OverlayService.class);
    if (grant != null) overlay.putExtra("screenGrant", grant);
    if (Build.VERSION.SDK_INT >= 26) startForegroundService(overlay);
    else startService(overlay);
    startButton.postDelayed(this::refreshStartButton, 200);
  }

  private void openAccessibilitySettings() {
    ComponentName service = new ComponentName(this, QuestionAccessibilityService.class);
    Intent details = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS");
    if (Build.VERSION.SDK_INT >= 26) details.putExtra(Intent.EXTRA_COMPONENT_NAME, service);
    details.setData(Uri.parse("package:" + getPackageName()));
    try {
      startActivity(details);
    } catch (Exception ignored) {
      try {
        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
      } catch (RuntimeException unsupported) {
        toast("请在系统设置中搜索无障碍，选择学不通 · 学习通读题");
      }
    }
  }

  void refreshStatus() {
    updateCaptureModes();
    refreshStartButton();
    if (!executor.isShutdown())
      executor.execute(
          () -> {
            try (com.xuebutong.app.bank.BankStore b = new com.xuebutong.app.bank.BankStore(this)) {
              int n = b.count("");
              runOnUiThread(() -> bankBadge.setText(n == 0 ? "导入题目" : n + " 道"));
            } catch (Exception e) {
              runOnUiThread(() -> bankBadge.setText("读取失败"));
            }
          });
  }

  private void refreshStartButton() {
    refreshWindowGuide();
    boolean on = OverlayService.isRunning();
    statusTitle.setText(on ? "搜题已开启" : screenshot() ? "截图找答案" : "读题找答案");
    startLabel.setText(on ? "停止搜题" : "启动搜题");
    startButton.setBackground(roundRect(on ? 0xff34313d : 0xffc32d3c, 15));
    startButton.setContentDescription(on ? "停止搜题服务" : "启动搜题服务");
  }

  private Dialog showCustomDialog(View view, boolean cancelable) {
    Dialog dialog = new Dialog(this);
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    dialog.setContentView(view);
    dialog.setCancelable(cancelable);
    Window window = dialog.getWindow();
    if (window != null) {
      window.setBackgroundDrawable(roundRect(SURFACE, 14));
      window.setLayout(
          WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
    }
    dialog.show();
    if (window != null)
      window.setLayout(
          (int) (getResources().getDisplayMetrics().widthPixels * .90f),
          WindowManager.LayoutParams.WRAP_CONTENT);
    return dialog;
  }

  Dialog showTallDialog(View view, float heightFraction) {
    Dialog dialog = new Dialog(this);
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    dialog.setContentView(
        view,
        new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    dialog.setCancelable(true);
    dialog.show();
    Window window = dialog.getWindow();
    if (window != null) {
      window.setBackgroundDrawable(roundRect(SURFACE, 8));
      int width = Math.round(getResources().getDisplayMetrics().widthPixels * .94f);
      int height = Math.round(getResources().getDisplayMetrics().heightPixels * heightFraction);
      window.setLayout(width, height);
    }
    return dialog;
  }

  ImageView iconImage(int resource, int tint) {
    ImageView icon = new ImageView(this);
    icon.setImageResource(resource);
    icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    if (tint != Color.TRANSPARENT) icon.setColorFilter(tint);
    return icon;
  }

  ImageButton iconButton(int resource, int tint, String description) {
    ImageButton button = new ImageButton(this);
    button.setImageResource(resource);
    button.setColorFilter(tint);
    button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    button.setPadding(dp(10), dp(10), dp(10), dp(10));
    button.setBackgroundColor(Color.TRANSPARENT);
    button.setContentDescription(description);
    return button;
  }

  View divider() {
    View divider = new View(this);
    divider.setBackgroundColor(LINE);
    return divider;
  }

  LinearLayout.LayoutParams dividerParams() {
    return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
  }

  LinearLayout.LayoutParams centeredParams(int width, int height) {
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(width), dp(height));
    params.gravity = Gravity.CENTER;
    return params;
  }

  EditText input(String hint, boolean password) {
    EditText e = new EditText(this);
    e.setHint(hint);
    e.setTextSize(15);
    e.setTextColor(INK);
    e.setHintTextColor(MUTED);
    e.setMinimumHeight(dp(50));
    e.setPadding(dp(14), dp(12), dp(14), dp(12));
    e.setBackground(roundRect(BACKGROUND, 8, LINE, 1));
    if (password)
      e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    return e;
  }

  Button primaryButton(String label, int color) {
    Button b = new Button(this);
    b.setText(label);
    b.setTextSize(15);
    b.setTextColor(Color.WHITE);
    b.setAllCaps(false);
    b.setMinHeight(dp(48));
    b.setPadding(dp(22), dp(10), dp(22), dp(10));
    b.setBackground(roundRect(color, 8));
    return b;
  }

  Button transparentButton(String label, int color) {
    Button b = new Button(this);
    b.setText(label);
    b.setTextColor(color);
    b.setTextSize(12);
    b.setAllCaps(false);
    b.setMinHeight(dp(40));
    b.setBackgroundColor(Color.TRANSPARENT);
    return b;
  }

  TextView errorText() {
    TextView t = centered("", 12, Color.rgb(244, 67, 54));
    t.setVisibility(View.GONE);
    return t;
  }

  void showError(TextView t, String value) {
    t.setText(value);
    t.setVisibility(View.VISIBLE);
  }

  private LinearLayout wrapDialogInput(View view) {
    LinearLayout l = vertical();
    l.setPadding(dp(20), 0, dp(20), 0);
    l.addView(view, matchWrap());
    return l;
  }

  TextView centered(String value, int size, int color) {
    TextView t = text(value, size, color);
    t.setGravity(Gravity.CENTER);
    return t;
  }

  private TextView centeredBold(String value, int size, int color) {
    TextView t = centered(value, size, color);
    t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    return t;
  }

  TextView text(String value, int size, int color) {
    TextView t = new TextView(this);
    t.setText(value);
    t.setTextSize(size);
    t.setTextColor(color);
    return t;
  }

  LinearLayout vertical() {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.VERTICAL);
    return l;
  }

  LinearLayout horizontal() {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.HORIZONTAL);
    return l;
  }

  android.graphics.drawable.GradientDrawable roundRect(int color, int radius) {
    return roundRect(color, radius, Color.TRANSPARENT, 0);
  }

  android.graphics.drawable.GradientDrawable roundRect(
      int color, int radius, int strokeColor, int stroke) {
    android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radius));
    if (stroke > 0) d.setStroke(dp(stroke), strokeColor);
    return d;
  }

  LinearLayout.LayoutParams matchWrap() {
    return new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
  }

  private LinearLayout.LayoutParams wrapWrap() {
    return new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
  }

  LinearLayout.LayoutParams weighted() {
    return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
  }

  LinearLayout.LayoutParams margins(LinearLayout.LayoutParams p, int l, int t, int r, int b) {
    p.setMargins(l, t, r, b);
    return p;
  }

  private SeekBar seek(int value, int max) {
    SeekBar s = new SeekBar(this);
    s.setMax(max);
    s.setProgress(Math.max(0, Math.min(max, value)));
    return s;
  }

  private void addSetting(LinearLayout l, String label, SeekBar value) {
    l.addView(text(label, 12, MUTED), margins(matchWrap(), 0, dp(8), 0, 0));
    l.addView(value, matchWrap());
  }

  JSONObject json(Object... pairs) {
    JSONObject o = new JSONObject();
    for (int i = 0; i + 1 < pairs.length; i += 2) {
      try {
        o.put(String.valueOf(pairs[i]), pairs[i + 1]);
      } catch (JSONException ignored) {
      }
    }
    return o;
  }

  private String normalizeHexColor(String value, String fallback) {
    try {
      int color = Color.parseColor(value.trim());
      return String.format(
          Locale.US, "#%02X%02X%02X", Color.red(color), Color.green(color), Color.blue(color));
    } catch (Exception ignored) {
      return normalizeHexColor(fallback, "#D4AF37");
    }
  }

  void toast(String value) {
    Toast.makeText(this, value, Toast.LENGTH_SHORT).show();
  }

  int dp(int value) {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }

  private final class ColorControl {
    final LinearLayout root;
    final View swatch;
    final TextView value;
    final String label;
    String color;
    int opacity;

    ColorControl(String label, String initial, int initialOpacity) {
      this.label = label;
      root = vertical();
      root.addView(text(label, 12, MUTED), matchWrap());
      LinearLayout row = horizontal();
      row.setGravity(Gravity.CENTER_VERTICAL);
      row.setPadding(dp(12), dp(8), dp(12), dp(8));
      row.setBackground(roundRect(Color.WHITE, 4, Color.rgb(215, 215, 215), 1));
      swatch = new View(MainActivity.this);
      LinearLayout.LayoutParams swatchParams = new LinearLayout.LayoutParams(dp(32), dp(32));
      swatchParams.rightMargin = dp(12);
      row.addView(swatch, swatchParams);
      value = text("", 14, Color.rgb(45, 45, 45));
      value.setTypeface(Typeface.MONOSPACE);
      row.addView(value, weighted());
      TextView action = text("选择颜色", 12, BLUE);
      row.addView(action, wrapWrap());
      root.addView(row, margins(matchWrap(), 0, dp(4), 0, 0));
      root.setFocusable(true);
      color = normalizeHexColor(initial, "#D4AF37");
      opacity = Math.max(0, Math.min(100, initialOpacity));
      render();
    }

    void setSelection(ColorSelection selection) {
      color = normalizeHexColor(selection.color, "#D4AF37");
      opacity = Math.max(0, Math.min(100, selection.opacity));
      render();
    }

    void setOpacity(int selectedOpacity) {
      opacity = Math.max(0, Math.min(100, selectedOpacity));
      render();
    }

    private void render() {
      int transparency = 100 - opacity;
      value.setText(opacity == 0 ? "白色（透明）" : color);
      int parsed = Color.parseColor(color);
      int display =
          opacity == 0
              ? Color.WHITE
              : Color.argb(
                  Math.round(opacity * 2.55f),
                  Color.red(parsed),
                  Color.green(parsed),
                  Color.blue(parsed));
      swatch.setBackground(roundRect(display, 4, Color.rgb(190, 190, 190), 1));
      root.setContentDescription(label + " " + value.getText() + " 透明度 " + transparency + "%");
    }
  }

  private static final class ColorSelection {
    final String color;
    final int opacity;

    ColorSelection(String color, int opacity) {
      this.color = color;
      this.opacity = opacity;
    }
  }

  private interface ColorSelectionHandler {
    void accept(ColorSelection selection);
  }
}
