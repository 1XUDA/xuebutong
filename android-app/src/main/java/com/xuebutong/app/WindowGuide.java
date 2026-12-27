package com.xuebutong.app;

import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.*;
import com.xuebutong.app.overlay.OverlayService;

/** 权限配置只由用户在系统页面完成，返回后读取实际连接状态。 */
final class WindowGuide extends Dialog {
  private final MainActivity a;
  private final int accent, tint, panel;
  private final Runnable start, accessibility, appearance;
  private TextView overlay, access, summary, primary, tip, subtitle, report, accessStep;
  private LinearLayout list;
  private Switch enhanced;
  private final Runnable sync = this::refresh;

  WindowGuide(MainActivity a, Runnable start, Runnable accessibility, Runnable appearance) {
    super(
        a,
        a.dark
            ? android.R.style.Theme_Material_NoActionBar
            : android.R.style.Theme_Material_Light_NoActionBar);
    this.a = a;
    this.start = start;
    this.accessibility = accessibility;
    this.appearance = appearance;
    accent = a.RED;
    tint = a.dark ? 0xff32252b : 0xffffe7df;
    panel = a.BACKGROUND;
  }

  private int dp(int i) {
    return a.dp(i);
  }

  private TextView label(String s, int size, int color, boolean bold) {
    TextView t = a.text(s, size, color);
    if (bold) t.setTypeface(null, Typeface.BOLD);
    t.setLineSpacing(dp(2), 1);
    return t;
  }

  private TextView action(String s, Runnable onClick) {
    TextView t = label(s, 14, accent, true);
    t.setGravity(Gravity.CENTER);
    t.setMinHeight(dp(44));
    t.setPadding(dp(8), 0, dp(8), 0);
    t.setOnClickListener(v -> onClick.run());
    return t;
  }

  private LinearLayout card() {
    LinearLayout c = a.vertical();
    c.setPadding(dp(15), dp(10), dp(15), dp(13));
    c.setBackground(a.roundRect(a.SURFACE, 18, a.LINE, 1));
    list.addView(c, a.margins(a.matchWrap(), 0, dp(11), 0, 0));
    return c;
  }

  private TextView step(LinearLayout c, int i, String title, View control) {
    return step(c, i, title, control, null);
  }

  private TextView step(LinearLayout c, int i, String title, View control, String tag) {
    LinearLayout row = a.horizontal();
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setMinimumHeight(dp(44));
    TextView n = label("0" + i, 13, Color.WHITE, true);
    n.setGravity(Gravity.CENTER);
    n.setBackground(a.roundRect(0xffc32d3c, 8));
    row.addView(n, dp(32), dp(26));
    LinearLayout names = a.horizontal();
    names.setGravity(Gravity.CENTER_VERTICAL);
    TextView name = label(title, 16, a.INK, true);
    names.addView(
        name,
        new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    if (tag != null) {
      TextView badge = label(tag, 10, accent, true);
      badge.setPadding(dp(6), dp(2), dp(6), dp(2));
      badge.setBackground(a.roundRect(tint, 6));
      names.addView(
          badge,
          a.margins(
              new LinearLayout.LayoutParams(
                  LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT),
              dp(6),
              dp(1),
              0,
              0));
    }
    row.addView(names, a.margins(a.weighted(), dp(10), 0, dp(5), 0));
    row.addView(control);
    c.addView(row, a.matchWrap());
    return name;
  }

  private TextView description(LinearLayout card, String help) {
    TextView text = label(help, 13, a.MUTED, false);
    text.setLineSpacing(dp(3), 1);
    card.addView(text, a.margins(a.matchWrap(), 0, dp(4), 0, 0));
    return text;
  }

  private Switch toggle(String key, String name) {
    Switch toggle = new Switch(a);
    toggle.setContentDescription(name);
    toggle.setChecked(a.store.boolSetting(key, true));
    toggle.setMinHeight(dp(44));
    toggle.setSwitchMinWidth(dp(52));
    android.graphics.drawable.GradientDrawable rail = a.roundRect(0xffc32d3c, 16);
    rail.setSize(dp(52), dp(30));
    rail.setColor(
        new ColorStateList(
            new int[][] {new int[] {android.R.attr.state_checked}, new int[0]},
            new int[] {0xffc32d3c, 0xffa6a5ad}));
    toggle.setTrackTintList(null);
    // 保留系统滑块自带的阴影，避免白色滑块在白色卡片上不可见。
    toggle.setThumbTintList(null);
    toggle.setTrackDrawable(rail);
    toggle.setSplitTrack(false);
    toggle.setOnCheckedChangeListener(
        (b, on) -> {
          a.store.setFlag(key, on);
          OverlayService.refreshOptions();
          refresh();
        });
    return toggle;
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    Window w = getWindow();
    if (w != null) {
      w.setStatusBarColor(a.SURFACE);
      w.setNavigationBarColor(a.SURFACE);
      if (!a.dark)
        w.getDecorView()
            .setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | (android.os.Build.VERSION.SDK_INT >= 26
                        ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                        : 0));
    }
    LinearLayout root = a.vertical();
    root.setBackgroundColor(panel);
    LinearLayout bar = a.horizontal();
    bar.setBackgroundColor(a.SURFACE);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    bar.addView(action("‹ 返回", this::dismiss), dp(72), dp(52));
    TextView title = label("悬浮窗配置引导", 18, a.INK, true);
    title.setGravity(Gravity.CENTER);
    bar.addView(title, a.weighted());
    bar.addView(
        action(
            "外观",
            () -> {
              dismiss();
              appearance.run();
            }),
        dp(72),
        dp(52));
    root.addView(bar, a.matchWrap());

    ScrollView scroll = new ScrollView(a);
    scroll.setFillViewport(true);
    list = a.vertical();
    list.setPadding(dp(16), dp(16), dp(16), dp(20));
    scroll.addView(list);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

    LinearLayout header = a.horizontal();
    header.setGravity(Gravity.CENTER_VERTICAL);
    header.addView(label("跨应用稳定显示", 20, a.INK, true), a.weighted());
    summary = label("", 12, accent, true);
    summary.setPadding(dp(10), dp(5), dp(10), dp(5));
    summary.setBackground(a.roundRect(tint, 10));
    header.addView(summary);
    list.addView(header, a.matchWrap());
    subtitle = label("", 13, a.MUTED, false);
    list.addView(subtitle, a.margins(a.matchWrap(), 0, dp(6), 0, dp(2)));

    LinearLayout one = card();
    enhanced = toggle("overlay_repair", "跨应用增强模式");
    step(one, 1, "跨应用增强模式", enhanced, "防消失");
    one.setOnClickListener(v -> enhanced.toggle());
    description(one, "开启辅助功能后，悬浮窗由无障碍服务持续显示，切换其他应用时不易被隐藏。不会强制显示系统安全页面。");

    LinearLayout two = card();
    overlay = action("", this::openOverlay);
    step(two, 2, "悬浮窗权限", overlay);
    description(two, "普通模式必须允许；增强模式连上无障碍后作为回退使用。在系统「显示在其他应用上层」中选择「学不通」。");
    two.setOnClickListener(v -> openOverlay());

    LinearLayout three = card();
    access = action("", accessibility);
    accessStep = step(three, 3, "无障碍服务", access);
    description(three, "在系统「无障碍 → 已下载的应用」中选择「学不通 · 学习通读题」，开启服务后返回。Android 13 以上若开关为灰色，请先在应用信息右上角允许受限设置。");
    TextView choice = description(three, "增强模式下由本服务显示悬浮窗并检测窗口切换；点按搜题时通过整屏文字识别读取题目，联网模式会把识别出的文字交给所选模型整理作答。");
    choice.setBackground(a.roundRect(tint, 10));
    choice.setTextColor(accent);
    choice.setPadding(dp(11), dp(8), dp(11), dp(8));
    three.setOnClickListener(v -> accessibility.run());

    LinearLayout four = card();
    Switch avoid = toggle("overlay_ime", "避开键盘");
    step(four, 4, "避开键盘", avoid);
    four.setOnClickListener(v -> avoid.toggle());
    description(four, "键盘弹出时临时上移，收起后恢复原位。应用内键盘可能不会向系统报告位置。");
    TextView h = label("当前状态", 16, a.INK, true);
    list.addView(h, a.margins(a.matchWrap(), dp(2), dp(17), 0, 0));
    report = description(card(), "");
    report.setTextColor(a.INK);

    LinearLayout footer = a.vertical();
    footer.setPadding(dp(16), dp(9), dp(16), dp(12));
    footer.setBackgroundColor(a.SURFACE);
    tip = label("", 12, a.MUTED, false);
    tip.setGravity(Gravity.CENTER);
    footer.addView(tip, a.margins(a.matchWrap(), 0, 0, 0, dp(7)));
    primary = action("", this::next);
    primary.setTextColor(Color.WHITE);
    primary.setTextSize(16);
    primary.setBackground(a.roundRect(0xffc32d3c, 15));
    footer.addView(primary, -1, dp(49));
    root.addView(footer, a.matchWrap());
    setContentView(root);
    if (w != null)
      w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
    refresh();
  }

  private void openOverlay() {
    try {
      a.startActivity(
          new Intent(
              Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
              Uri.parse("package:" + a.getPackageName())));
    } catch (RuntimeException unavailable) {
      try {
        a.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
      } catch (RuntimeException missing) {
        Toast.makeText(a, "请在系统设置中查找悬浮窗权限", Toast.LENGTH_LONG).show();
      }
    }
  }

  private void next() {
    switch (a.guideState().action()) {
      case OVERLAY:
        openOverlay();
        break;
      case ACCESS:
        accessibility.run();
        break;
      case START:
        dismiss();
        start.run();
        break;
      case LOCATE:
        String result = OverlayService.locate(a);
        dismiss();
        Toast.makeText(a, result, Toast.LENGTH_SHORT).show();
        break;
    }
  }

  private void update(TextView view, String value) {
    if (!value.contentEquals(view.getText())) view.setText(value);
  }

  void refresh() {
    if (primary == null) return;
    GuideState state = a.guideState();
    update(summary, state.badge());
    String subtitleText;
    if (!state.supported)
      subtitleText = "当前系统不支持无障碍悬浮窗，继续使用普通应用悬浮窗。";
    else if (state.enhancedActive())
      subtitleText = "增强模式已启用：悬浮窗由无障碍服务持续显示，切换应用更稳定。";
    else if (state.enhanced)
      subtitleText = "开启无障碍服务后，悬浮窗将由无障碍服务持续显示。";
    else subtitleText = "增强模式关闭，当前使用普通应用悬浮窗，可能被其他应用隐藏。";
    update(subtitle, subtitleText);
    update(accessStep, state.shot && !state.enhanced ? "无障碍服务（选用）" : "无障碍服务");
    update(overlay, state.allowed ? "已允许" : state.enhancedActive() ? "可省略" : "去授权");
    overlay.setTextColor(state.allowed || state.enhancedActive() ? a.GREEN : accent);
    update(access, state.accessStatus());
    access.setTextColor(state.connected ? a.GREEN : accent);
    update(report, OverlayService.diagnostics(a));
    update(primary, state.label());
    String hint;
    if (!state.canShow()) hint = "需要你在系统设置中允许显示悬浮窗。";
    else if (!state.supported && state.enhanced)
      hint = "当前系统不支持无障碍悬浮窗，已使用普通模式。";
    else if (state.enhanced && !state.connected)
      hint = state.enabled ? "开关已开启，正在等待系统连接无障碍服务。" : "增强模式需要开启无障碍服务。";
    else if (state.running) hint = "找回会移至屏幕左侧，过于透明时恢复不透明。";
    else hint = state.shot ? "下一步由系统确认截图授权。" : "已具备启动条件，点击下方按钮开始。";
    update(tip, hint);
    primary.removeCallbacks(sync);
    if (isShowing() && primary.hasWindowFocus()) primary.postDelayed(sync, 1250);
  }

  @Override
  public void onWindowFocusChanged(boolean focus) {
    super.onWindowFocusChanged(focus);
    if (primary == null) return;
    primary.removeCallbacks(sync);
    if (focus) refresh();
  }

  @Override
  protected void onStop() {
    if (primary != null) primary.removeCallbacks(sync);
    super.onStop();
  }
}
