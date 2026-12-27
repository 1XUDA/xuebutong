package com.xuebutong.app.overlay;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import com.xuebutong.app.accessibility.PageText;
import com.xuebutong.app.accessibility.QuestionAccessibilityService;
import com.xuebutong.app.answer.AnswerFormatter;
import com.xuebutong.app.answer.AnswerOptions;
import com.xuebutong.app.answer.AnswerSettingsActivity;
import com.xuebutong.app.bank.BankStore;
import com.xuebutong.app.bank.QuestionMatcher;
import com.xuebutong.app.data.AppStore;
import com.xuebutong.app.data.Providers;
import com.xuebutong.app.net.ModelClient;
import com.xuebutong.app.net.QueryEngine;
import com.xuebutong.app.net.QuestionRecognition;
import com.xuebutong.app.screen.*;
import java.util.Iterator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;

public final class OverlayService extends Service {
  public static final String ACTION_RELOAD_APPEARANCE =
      "com.xuebutong.app.action.RELOAD_APPEARANCE";
  public static final String ACTION_REFORMAT_ANSWER = "com.xuebutong.app.action.REFORMAT_ANSWER";
  public static final String ACTION_HIDE_ANSWER_SETTINGS =
      "com.xuebutong.app.action.HIDE_ANSWER_SETTINGS";
  private static final int NOTIFICATION_ID = 5101;
  private static final String CHANNEL_ID = "xuebutong_overlay";
  private static volatile boolean running;
  private static java.lang.ref.WeakReference<OverlayService> live =
      new java.lang.ref.WeakReference<>(null);
  private final WindowState recovery = new WindowState();
  private WindowState ballPosition = new WindowState(), answerPosition = new WindowState();
  private View.OnAttachStateChangeListener ballListener;
  private String lastWindowEvent = "暂无异常";
  private String lastHostEvent = "尚未选择";
  private boolean stopping;
  private final Runnable repair = this::repairBall;
  private boolean queued, dragging, temporarilyHidden;
  private OverlayHost host, legacyHost;
  private boolean accessibilityHostDenied;
  private static final long WATCH_MS = 1500;
  private final Runnable watch = this::watchWindows;
  private final Runnable reflow =
      () -> {
        queued = false;
        checkVisibleBounds();
      };

  // 无障碍悬浮窗的窗口操作统一经过宿主；普通模式仍是应用悬浮窗。
  private OverlayHost chooseHost() {
    if (!accessibilityHostDenied
        && Build.VERSION.SDK_INT >= 26
        && store.boolSetting("overlay_repair", true)) {
      OverlayHost accessibility = QuestionAccessibilityService.overlayHost();
      if (accessibility != null && accessibility.windowManager() != null) return accessibility;
    }
    if (legacyHost == null) legacyHost = OverlayHost.legacy(this);
    return legacyHost;
  }

  private Context ui() {
    return host != null && host.context() != null ? host.context() : this;
  }

  private void syncHost() {
    if (stopping || store == null) return;
    OverlayHost next = chooseHost();
    if (host == next) {
      updateWatch();
      return;
    }
    if (host == null) {
      host = next;
      windowManager = host.windowManager();
      lastHostEvent = "使用" + host.label();
      updateWatch();
      return;
    }
    if (bubbleParams != null && bubble != null) {
      store.saveBubblePosition(bubbleParams.x, ballPosition.preferred(bubbleParams.y));
    }
    if (picker != null) cancelSearch();
    persistCurrentAnswerPosition();
    removeView(answerView);
    removeView(bubble);
    bubble = null;
    host = next;
    windowManager = host.windowManager();
    lastHostEvent = "已切换到" + host.label() + " · " + host.typeName();
    lastWindowEvent = "窗口宿主已切换";
    showBubble();
    if (visibleAnswers != null && !answerHiddenForSettings) showAnswers(visibleQuestion, visibleAnswers);
    updateWatch();
  }

  private void updateWatch() {
    main.removeCallbacks(watch);
    if (!stopping
        && running
        && store != null
        && host != null
        && host.isAccessibility()
        && store.boolSetting("overlay_repair", true)) {
      main.postDelayed(watch, WATCH_MS);
    }
  }

  // 无障碍悬浮窗的定时自检：被系统/OEM 隐藏或脱落时按限次重建，不读取任何页面内容。
  private void watchWindows() {
    if (stopping
        || store == null
        || host == null
        || !host.isAccessibility()
        || !store.boolSetting("overlay_repair", true)) return;
    boolean hiddenByUs = answerHiddenForSettings || picker != null || dragging;
    if (!hiddenByUs && bubble != null && bubble.getVisibility() == View.VISIBLE) {
      boolean ok =
          bubble.isAttachedToWindow()
              && bubble.getWindowVisibility() == View.VISIBLE
              && bubble.isShown();
      if (!ok) {
        if (recovery.canRepair(running, true, false, false, android.os.SystemClock.elapsedRealtime())) {
          lastWindowEvent = "无障碍悬浮窗不可见，正在重建";
          rebuildWindows();
        } else {
          lastWindowEvent = "无障碍悬浮窗暂不可见，稍后重试";
        }
      }
    }
    main.postDelayed(watch, WATCH_MS);
  }

  private void rebuildWindows() {
    if (stopping) return;
    if (picker != null) cancelSearch();
    persistCurrentAnswerPosition();
    removeView(answerView);
    if (bubbleParams != null && bubble != null) {
      store.saveBubblePosition(bubbleParams.x, ballPosition.preferred(bubbleParams.y));
    }
    removeView(bubble);
    bubble = null;
    showBubble();
    if (visibleAnswers != null && !answerHiddenForSettings) showAnswers(visibleQuestion, visibleAnswers);
  }

  private boolean addWindow(View view, WindowManager.LayoutParams params) {
    if (windowManager == null) return false;
    try {
      windowManager.addView(view, params);
      return true;
    } catch (RuntimeException problem) {
      lastWindowEvent = "窗口添加失败";
      return false;
    }
  }

  // 无障碍服务连接/断开后由它调用；重新允许尝试无障碍宿主。
  public static void onAccessibilityChanged() {
    OverlayService service = live.get();
    if (service == null) return;
    service.accessibilityHostDenied = false;
    service.main.post(service::syncHost);
  }

  public static OverlayHost currentHost() {
    OverlayService service = live.get();
    return service == null ? null : service.host;
  }

  private void queueCheck() {
    // 连续切换甚至持续触发窗口事件时也要完成一次检查，不能一直推迟。
    if (!queued
        && !stopping
        && running
        && store != null
        && store.boolSetting("overlay_repair", true)) {
      queued = true;
      main.postDelayed(reflow, 240);
    }
  }

  // 使用已启用的无障碍服务发来的页面切换通知，合并短时间的多次布局变化。
  public static void onWindowChanged() {
    OverlayService service = live.get();
    if (service != null) service.queueCheck();
  }

  private void checkVisibleBounds() {
    if (bubble == null
        || !WindowState.canCheck(
            running && !stopping,
            store.boolSetting("overlay_repair", true),
            picker != null || answerHiddenForSettings || dragging,
            bubble.isAttachedToWindow(),
            bubble.getWindowVisibility() == View.VISIBLE && bubble.isShown())) return;
    adjustVisible(bubble, bubbleParams, ballPosition);
    adjustVisible(answerView, answerParams, answerPosition);
  }

  private void adjustVisible(View view, WindowManager.LayoutParams p, WindowState pos) {
    if (view == null
        || p == null
        || !view.isAttachedToWindow()
        || !view.isShown()
        || view.getWindowVisibility() != View.VISIBLE) return;
    int x = p.x, y = p.y;
    clampPosition(view, p);
    if (x != p.x || y != p.y) {
      updateLayout(view, p);
      if (view == bubble) lastWindowEvent = "已校正悬浮球位置";
    }
    if (store.boolSetting("overlay_ime", true)) {
      view.requestApplyInsets();
      fitKeyboard(view, p, pos);
    }
  }

  // 只在用户于应用内明确点按时调用，不启动服务，不修改其他应用或系统权限。
  public static String locate(android.content.Context context) {
    OverlayService service = live.get();
    boolean accessibilityHost =
        service != null && service.host != null && service.host.isAccessibility();
    if (!accessibilityHost && !android.provider.Settings.canDrawOverlays(context))
      return "请先允许悬浮窗权限";
    if (service == null || service.stopping || !running) return "请先启动悬浮窗搜题";
    if (service.answerHiddenForSettings || service.picker != null || service.searching)
      return "请先结束当前操作";
    if (service.bubble == null || !service.bubble.isAttachedToWindow()) return "窗口尚未挂载，请稍后重试";
    if (service.bubble.getWindowVisibility() != View.VISIBLE || !service.bubble.isShown())
      return "当前窗口不可见，请返回普通页面后重试";
    service.ballPosition.resetInsets();
    WindowManager.LayoutParams params = service.bubbleParams;
    params.x = service.dp(24);
    params.y = service.getResources().getDisplayMetrics().heightPixels / 3;
    service.clampPosition(service.bubble, params);
    if (!service.updateLayout(service.bubble, params)) return "未能移动悬浮球，请重新启动搜题";
    service.store.saveBubblePosition(params.x, params.y);
    if (service.store.intSetting("floatAlpha", 100) < 30) {
      service.store.restoreBubbleOpacity();
      service.paintDot();
    }
    service.lastWindowEvent = "已找回悬浮球";
    service.queueCheck();
    return "悬浮球已移至屏幕左侧";
  }

  private final class BubbleFrame extends FrameLayout {
    BubbleFrame(Context context) {
      super(context);
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
      super.onWindowVisibilityChanged(visibility);
      if (this != bubble || stopping || answerHiddenForSettings || picker != null) return;
      if (visibility != VISIBLE) {
        temporarilyHidden = true;
        lastWindowEvent = "窗口暂时不可见";
        dragging = false;
      } else {
        if (temporarilyHidden) lastWindowEvent = "窗口恢复可见";
        temporarilyHidden = false;
        queueCheck();
      }
    }
  }

  public static String diagnostics(android.content.Context context) {
    OverlayService service = live.get();
    boolean allowed = android.provider.Settings.canDrawOverlays(context);
    String summary =
        "悬浮窗权限  "
            + (allowed ? "已允许" : "未允许")
            + "\n无障碍服务  "
            + (QuestionAccessibilityService.isConnected()
                ? "已连接"
                : QuestionAccessibilityService.isEnabled(context) ? "已开启，未连接" : "未开启");
    if (!running || service == null || service.stopping) {
      String notice = new AppStore(context).stringSetting("host_notice", "");
      return summary
          + "\n搜题服务  未启动\n悬浮球  未挂载"
          + (notice.isEmpty() ? "" : "\n恢复记录  " + notice);
    }
    String mode =
        service.host == null
            ? "未选择"
            : service.host.label() + " · " + service.host.typeName();
    View ball = service.bubble;
    String state =
        ball == null || !ball.isAttachedToWindow()
            ? "未挂载"
            : service.answerHiddenForSettings || service.picker != null
                ? "应用暂时隐藏"
                : ball.getWindowVisibility() != View.VISIBLE || !ball.isShown()
                    ? "已挂载，当前不可见"
                    : "已挂载";
    return summary
        + "\n搜题服务  运行中\n悬浮模式  "
        + mode
        + "\n悬浮球  "
        + state
        + "\n窗口记录  "
        + service.lastWindowEvent
        + "\n宿主记录  "
        + service.lastHostEvent
        + "\n已挂载只表示窗口已注册。增强模式使用无障碍悬浮窗，普通隐藏悬浮窗的页面不会隐藏它；系统安全页面仍可能隐藏。";
  }

  // 只对真实的意外脱落做限次恢复。系统临时隐藏窗口时不做任何处理。
  private void repairBall() {
    if (bubble == null
        || stopping
        || bubble.isAttachedToWindow()
        || answerHiddenForSettings
        || picker != null
        || bubble.getVisibility() != View.VISIBLE) return;
    boolean permitted =
        host != null && (host.isAccessibility() || android.provider.Settings.canDrawOverlays(this));
    if (!store.boolSetting("overlay_repair", true)
        || !recovery.canRepair(
            running,
            permitted,
            bubble.isAttachedToWindow(),
            answerHiddenForSettings || picker != null,
            android.os.SystemClock.elapsedRealtime())) {
      if (host != null && host.isAccessibility()) {
        // 无障碍宿主下短暂脱落由看门狗下一轮继续尝试，不直接停止搜题服务。
        lastWindowEvent = "悬浮球意外脱落，稍后重试";
      } else stopForWindow();
      return;
    }
    cancelSearch();
    dismissAnswers();
    removeView(bubble);
    bubble = null;
    lastWindowEvent = "正在重新挂载悬浮球";
    showBubble();
  }

  private void stopForWindow() {
    if (stopping) return;
    stopping = true;
    if (store != null) store.setFlag("overlay_active", false);
    android.widget.Toast.makeText(this, "无法显示悬浮球，请检查悬浮窗权限并重新启动搜题", android.widget.Toast.LENGTH_LONG)
        .show();
    stopSelf();
  }

  private void trackKeyboard(View view, WindowManager.LayoutParams params, WindowState position) {
    view.setOnApplyWindowInsetsListener(
        (v, insets) -> {
          v.post(() -> fitKeyboard(v, params, position));
          return v.onApplyWindowInsets(insets);
        });
    view.getViewTreeObserver().addOnGlobalLayoutListener(() -> fitKeyboard(view, params, position));
    view.requestApplyInsets();
  }

  private void fitKeyboard(View view, WindowManager.LayoutParams p, WindowState position) {
    if (stopping
        || (view != bubble && view != answerView)
        || !view.isAttachedToWindow()
        || view.getHeight() <= 0
        || view.getWindowVisibility() != View.VISIBLE) return;
    android.view.WindowInsets insets = view.getRootWindowInsets();
    if (insets == null) return;
    int bottom;
    boolean visible;
    if (Build.VERSION.SDK_INT >= 30) {
      int ime = android.view.WindowInsets.Type.ime();
      // 小窗自身的 Insets 可能只有与键盘重叠的部分，要优先取整个显示区域的边界。
      int height = getResources().getDisplayMetrics().heightPixels;
      int fullInset = 0;
      boolean fullVisible = false;
      android.graphics.Rect bounds = new android.graphics.Rect();
      int[] imeOut = new int[2];
      if (host != null && host.imeArea(bounds, imeOut)) {
        height = bounds.height();
        fullInset = imeOut[0];
        fullVisible = imeOut[1] != 0;
      }
      int inset = Math.max(fullInset, insets.getInsets(ime).bottom);
      visible = (fullVisible || insets.isVisible(ime)) && inset > 0;
      bottom = height - inset;
    } else {
      android.graphics.Rect frame = new android.graphics.Rect();
      view.getWindowVisibleDisplayFrame(frame);
      bottom = frame.bottom;
      visible = bottom > 0 && getResources().getDisplayMetrics().heightPixels - bottom > dp(100);
    }
    if (dragging && view == bubble) return;
    visible = visible && store.boolSetting("overlay_ime", true);
    int y = position.fit(p.y, view.getHeight(), bottom, dp(8), visible);
    if (y == p.y) return;
    p.y = y;
    updateLayout(view, p);
  }

  private boolean updateLayout(View view, WindowManager.LayoutParams p) {
    if (view == null || !view.isAttachedToWindow()) return false;
    try {
      windowManager.updateViewLayout(view, p);
      return true;
    } catch (RuntimeException e) {
      lastWindowEvent = "窗口位置更新失败";
      return false;
    }
  }

  private final Handler main = new Handler(Looper.getMainLooper());
  private final ExecutorService workers = Executors.newFixedThreadPool(2);
  private final AtomicInteger searchSequence = new AtomicInteger();
  private WindowManager windowManager;
  private FrameLayout bubble;
  private TextView dot;
  private TextView indicator;
  private ProgressBar spinner;
  private String lastError;
  private final Runnable restoreBall =
      () -> {
        lastError = null;
        updateBall();
      };
  private final Runnable closeAnswer = this::dismissAnswers;
  private boolean screenshotMode;
  private QueryEngine engine;
  private AreaPicker picker;
  private ScreenCapture capture;
  private LocalOcr ocr;
  private WindowManager.LayoutParams bubbleParams;
  private View answerView;
  private WindowManager.LayoutParams answerParams;
  private String answerMode;
  private String visibleQuestion;
  private JSONObject visibleAnswers;
  private boolean answerHiddenForSettings;
  private AppStore store;
  private volatile boolean searching;

  public static boolean isRunning() {
    return running;
  }

  @Override
  public void onCreate() {
    super.onCreate();
    running = true;
    live = new java.lang.ref.WeakReference<>(this);
    store = new AppStore(this);
    store.setFlag("overlay_active", true);
    store.set("host_notice", "");
    createNotificationChannel();
    screenshotMode = "shot".equals(AppStore.captureMode(this));
    if (Build.VERSION.SDK_INT >= 34)
      startForeground(
          NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
    else startForeground(NOTIFICATION_ID, buildNotification());
    // 学习通搜题通过无障碍截图 + 本地 OCR，不占用 MediaProjection；截图搜题保持原流程。
    if (screenshotMode) {
      capture =
          new ScreenCapture(
              this,
              () -> {
                // 屏幕共享被结束时不停止搜题服务，避免悬浮球跟着消失。
                cancelSearch();
                warn("屏幕共享已结束，请回到学不通重新启动搜题");
              });
    }
    ocr = new LocalOcr(this);
    host = chooseHost();
    windowManager = host.windowManager();
    lastHostEvent = "使用" + host.label() + " · " + host.typeName();
    showBubble();
    updateWatch();
  }

  @Override
  public int onStartCommand(Intent intent, int flags, int startId) {
    if (intent != null && ACTION_RELOAD_APPEARANCE.equals(intent.getAction())) {
      reloadAppearance();
    }
    if (intent != null && ACTION_HIDE_ANSWER_SETTINGS.equals(intent.getAction())) {
      answerHiddenForSettings = true;
      if (bubble != null) bubble.setVisibility(View.GONE);
      persistCurrentAnswerPosition();
      removeView(answerView);
    }
    if (intent != null && ACTION_REFORMAT_ANSWER.equals(intent.getAction())) {
      answerHiddenForSettings = false;
      if (bubble != null) bubble.setVisibility(View.VISIBLE);
      if (bubble != null && !bubble.isAttachedToWindow()) main.postDelayed(repair, 700);
      if (visibleAnswers != null) showAnswers(visibleQuestion, visibleAnswers);
    }
    if (screenshotMode && intent != null && intent.hasExtra("screenGrant")) {
      try {
        if (Build.VERSION.SDK_INT >= 29)
          startForeground(
              NOTIFICATION_ID,
              buildNotification(),
              ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        capture.start(intent.getParcelableExtra("screenGrant"));
      } catch (RuntimeException e) {
        warn("屏幕共享授权失效，请重新启动搜题");
      }
    }
    return START_NOT_STICKY;
  }

  private void reloadAppearance() {
    cancelSearch();
    searching = false;
    updateBall();
    searchSequence.incrementAndGet();
    removeView(answerView);
    visibleQuestion = null;
    visibleAnswers = null;
    removeView(bubble);
    bubble = null;
    showBubble();
  }

  @Override
  public void onDestroy() {
    stopping = true;
    main.removeCallbacks(repair);
    main.removeCallbacks(reflow);
    main.removeCallbacks(watch);
    live.clear();
    running = false;
    if (store != null) store.setFlag("overlay_active", false);
    cancelSearch();
    searchSequence.incrementAndGet();
    main.removeCallbacks(restoreBall);
    main.removeCallbacks(closeAnswer);
    workers.shutdownNow();
    if (capture != null) capture.stop();
    if (ocr != null) new Thread(ocr::close, "OCR-close").start();
    removeView(answerView);
    removeView(bubble);
    bubble = null;
    host = null;
    super.onDestroy();
  }

  @Override
  public IBinder onBind(Intent intent) {
    return null;
  }

  private void showBubble() {
    if (stopping) return;
    if (host == null || windowManager == null) {
      host = chooseHost();
      windowManager = host.windowManager();
    }
    if (!host.isAccessibility() && !android.provider.Settings.canDrawOverlays(this)) {
      stopForWindow();
      return;
    }
    Context ui = ui();
    int touchSize = dp(store.intSetting("floatSize", 28));
    int dotSize = Math.max(dp(8), Math.round(touchSize * .36f));
    dragging = false;
    temporarilyHidden = false;
    bubble = new BubbleFrame(ui);
    dot = new TextView(ui);
    paintDot();
    FrameLayout.LayoutParams dotParams =
        new FrameLayout.LayoutParams(dotSize, dotSize, Gravity.CENTER);
    bubble.addView(dot, dotParams);
    indicator = new TextView(ui);
    indicator.setText("!");
    indicator.setTextColor(Color.WHITE);
    indicator.setGravity(Gravity.CENTER);
    indicator.setTextSize(16);
    indicator.setBackground(circle(0xffb44e26));
    bubble.addView(indicator, new FrameLayout.LayoutParams(touchSize, touchSize, Gravity.CENTER));
    spinner = new ProgressBar(ui, null, android.R.attr.progressBarStyleSmall);
    bubble.addView(spinner, new FrameLayout.LayoutParams(touchSize, touchSize, Gravity.CENTER));
    updateBall();

    bubbleParams = overlayParams(touchSize, touchSize);
    bubbleParams.gravity = Gravity.TOP | Gravity.START;
    restoreBallCoordinates();
    ballPosition = new WindowState();
    ballListener =
        new View.OnAttachStateChangeListener() {
          @Override
          public void onViewAttachedToWindow(View view) {
            main.removeCallbacks(repair);
            if ("正在重新挂载悬浮球".equals(lastWindowEvent)) lastWindowEvent = "已恢复意外脱落的悬浮球";
            queueCheck();
          }

          @Override
          public void onViewDetachedFromWindow(View view) {
            if (view != bubble || stopping) return;
            dragging = false;
            lastWindowEvent = "悬浮球意外脱落";
            main.removeCallbacks(repair);
            main.postDelayed(repair, 700);
          }
        };
    bubble.addOnAttachStateChangeListener(ballListener);
    try {
      windowManager.addView(bubble, bubbleParams);
    } catch (RuntimeException problem) {
      if (host.isAccessibility()) {
        // 无障碍窗口挂载失败时退回应用悬浮窗，避免整条搜题服务停掉。
        accessibilityHostDenied = true;
        lastHostEvent = "无障碍悬浮窗挂载失败，已回退应用悬浮窗";
        lastWindowEvent = "无障碍窗口添加失败";
        host = null;
        windowManager = null;
        showBubble();
        return;
      }
      stopForWindow();
      return;
    }
    trackKeyboard(bubble, bubbleParams, ballPosition);
    if (answerHiddenForSettings) bubble.setVisibility(View.GONE);
    bubble.setOnTouchListener(new BubbleTouchListener());
    updateWatch();
  }

  private void restoreBallCoordinates() {
    bubbleParams.x = store.intSetting("floatPosX", dp(16));
    bubbleParams.y = store.intSetting("floatPosY",
        getResources().getDisplayMetrics().heightPixels - bubbleParams.height - dp(120));
    clampPosition(bubble, bubbleParams);
  }

  private void paintDot() {
    int alpha = Math.round(store.intSetting("floatAlpha", 100) * 2.55f);
    int color = parseColor(store.stringSetting("floatColor", "#D4AF37"), Color.rgb(212, 175, 55));
    GradientDrawable fill =
        circle(Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color)));
    // 在相近底色上保持轮廓，保持用户原有的透明度选择。
    if (store.boolSetting("overlay_repair", true)) {
      int edge = Color.luminance(color) > .35f ? 0x242330 : 0xffffff;
      fill.setStroke(Math.max(1, dp(1)), (alpha * 3 / 4 << 24) | edge);
    }
    dot.setBackground(fill);
  }

  public static void refreshOptions() {
    OverlayService s = live.get();
    if (s == null || s.stopping) return;
    s.accessibilityHostDenied = false;
    s.syncHost();
    if (s.bubble == null || s.dot == null) return;
    s.paintDot();
    s.bubble.requestApplyInsets();
    if (s.answerView != null) s.answerView.requestApplyInsets();
    s.queueCheck();
  }

  private final class BubbleTouchListener implements View.OnTouchListener {
    private int startX;
    private int startY;
    private float downX;
    private float downY;
    private long downAt;
    private boolean moved;

    @Override
    public boolean onTouch(View view, MotionEvent event) {
      switch (event.getActionMasked()) {
        case MotionEvent.ACTION_DOWN:
          dragging = true;
          startX = bubbleParams.x;
          startY = bubbleParams.y;
          downX = event.getRawX();
          downY = event.getRawY();
          downAt = System.currentTimeMillis();
          moved = false;
          return true;
        case MotionEvent.ACTION_MOVE:
          int dx = Math.round(event.getRawX() - downX);
          int dy = Math.round(event.getRawY() - downY);
          if (Math.abs(dx) > 8 || Math.abs(dy) > 8) moved = true;
          if (moved) {
            bubbleParams.x = startX + dx;
            bubbleParams.y = startY + dy;
            clampPosition(bubble, bubbleParams);
            bubbleParams.y = ballPosition.drag(bubbleParams.y, bubble.getHeight(), dp(8));
            updateLayout(bubble, bubbleParams);
          }
          return true;
        case MotionEvent.ACTION_UP:
        case MotionEvent.ACTION_CANCEL:
          dragging = false;
          queueCheck();
          if (moved)
            store.saveBubblePosition(bubbleParams.x, ballPosition.preferred(bubbleParams.y));
          if (event.getActionMasked() == MotionEvent.ACTION_UP
              && !moved
              && System.currentTimeMillis() - downAt < 500) onBubbleClick();
          return true;
        default:
          return true;
      }
    }
  }

  private void onBubbleClick() {
    if (answerView != null) {
      dismissAnswers();
      return;
    }
    if (searching) {
      cancelSearch();
      return;
    }
    if (lastError != null) {
      showReason();
      return;
    }
    vibrate();
    startSearch();
  }

  private void updateBall() {
    if (bubble == null || spinner == null) return;
    spinner.setVisibility(searching && !screenshotMode ? View.VISIBLE : View.GONE);
    if (screenshotMode) {
      indicator.setText(searching ? "×" : "!");
      indicator.setBackground(circle(searching ? 0xccba293b : 0xffb44e26));
    }
    indicator.setVisibility(
        lastError != null || screenshotMode && searching ? View.VISIBLE : View.GONE);
    bubble.setContentDescription(lastError != null ? "查看失败原因" : searching ? "正在搜题，点击取消" : "搜题");
  }

  private void warn(String message) {
    main.removeCallbacks(restoreBall);
    lastError = message;
    updateBall();
    main.postDelayed(restoreBall, 8000);
  }

  private void showReason() {
    visibleQuestion = null;
    visibleAnswers = null;
    String reason = lastError;
    main.removeCallbacks(restoreBall);
    restoreBall.run();
    TextView detail = baseAnswerText(14);
    detail.setTextColor(Color.WHITE);
    detail.setPadding(dp(12), dp(10), dp(12), dp(10));
    detail.setBackground(roundRect(0xef263238, 8));
    detail.setText(reason);
    ScrollView content = new ScrollView(ui());
    content.addView(detail);
    int width = Math.min(dp(290), getResources().getDisplayMetrics().widthPixels - dp(16));
    int maxHeight = getResources().getDisplayMetrics().heightPixels / 2;
    detail.measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
    int height = Math.min(maxHeight, detail.getMeasuredHeight());
    WindowManager.LayoutParams p = overlayParams(width, height);
    p.gravity = Gravity.TOP | Gravity.START;
    p.x =
        Math.max(
            0, Math.min(bubbleParams.x, getResources().getDisplayMetrics().widthPixels - width));
    p.y =
        bubbleParams.y > height + dp(8)
            ? bubbleParams.y - height - dp(6)
            : Math.min(
                bubbleParams.y + dp(44), getResources().getDisplayMetrics().heightPixels - height);
    if (!addWindow(content, p)) {
      stopForWindow();
      return;
    }
    answerView = content;
    answerPosition = new WindowState();
    trackKeyboard(content, p, answerPosition);
    detail.setOnClickListener(v -> removeView(content));
  }

  private void cancelSearch() {
    searchSequence.incrementAndGet();
    if (engine != null) engine.cancel();
    if (picker != null) {
      removeView(picker);
      picker = null;
    }
    if (bubble != null) bubble.setVisibility(View.VISIBLE);
    searching = false;
    updateBall();
  }

  @Override
  public void onConfigurationChanged(android.content.res.Configuration config) {
    super.onConfigurationChanged(config);
    if (stopping || bubble == null) return;
    // 横竖屏、多窗口和键盘配置变动时保留现有窗口，避免先移除再添加造成闪退或丢窗。
    if (picker != null) cancelSearch();
    dragging = false;
    ballPosition.resetInsets();
    answerPosition.resetInsets();
    if (bubble.isAttachedToWindow() && bubble.getWindowVisibility() == View.VISIBLE) {
      restoreBallCoordinates();
      updateLayout(bubble, bubbleParams);
      bubble.requestApplyInsets();
      adjustVisible(answerView, answerParams, answerPosition);
    }
    // 回调触发时资源配置可能还停留在旧方向，下一帧按新的窗口边界再校正一次。
    bubble.post(this::reapplyAfterConfig);
    queueCheck();
  }

  private void reapplyAfterConfig() {
    if (stopping
        || bubble == null
        || !bubble.isAttachedToWindow()
        || bubble.getWindowVisibility() != View.VISIBLE) return;
    restoreBallCoordinates();
    updateLayout(bubble, bubbleParams);
    bubble.requestApplyInsets();
    checkVisibleBounds();
  }

  private void startSearch() {
    searching = true;
    int id = searchSequence.incrementAndGet();
    updateBall();
    QueryEngine task = new QueryEngine(this, store, formattedPrompt());
    engine = task;
    if (!screenshotMode) {
      // 学习通搜题：Android 11+ 用无障碍截图 + 本地 OCR 整屏识字；旧系统回退无障碍文字。
      if (Build.VERSION.SDK_INT >= 30)
        workers.execute(() -> runSearch(id, task, new RectF(0, 0, 1, 1)));
      else workers.execute(() -> runSearch(id, task, null));
      return;
    }
    if (!store.boolSetting("select_area", true)) {
      workers.execute(() -> runSearch(id, task, new RectF(0, 0, 1, 1)));
      return;
    }
    bubble.setVisibility(View.INVISIBLE);
    picker =
        new AreaPicker(
            ui(),
            area -> {
              removeView(picker);
              picker = null;
              if (area == null) {
                cancelSearch();
                return;
              }
              bubble.setVisibility(View.VISIBLE);
              main.postDelayed(
                  () -> {
                    if (id == searchSequence.get())
                      workers.execute(() -> runSearch(id, task, area));
                  },
                  220);
            });
    WindowManager.LayoutParams layout = overlayParams(-1, -1);
    layout.gravity = Gravity.TOP | Gravity.START;
    if (!addWindow(picker, layout)) {
      cancelSearch();
      warn("无法打开框选窗口，请检查悬浮窗权限");
    }
  }

  private void runSearch(int id, QueryEngine task, RectF area) {
    long start = android.os.SystemClock.elapsedRealtime();
    try {
      if (id != searchSequence.get()) return;
      if (area != null) imageSearch(id, task, area);
      else textSearch(id, task);
    } catch (InterruptedException stop) {
      Thread.currentThread().interrupt();
      failSearch(id, "已取消本次搜题");
    } catch (Exception ex) {
      failSearch(
          id,
          ex instanceof IllegalStateException && ex.getMessage() != null
              ? ex.getMessage()
              : "未能完成搜题，请检查授权和网络");
    } finally {
      task.finish();
      if (id == searchSequence.get())
        store.set(
            "diagnostics",
            (screenshotMode ? "截图" : "整屏识字")
                + " · "
                + (android.os.SystemClock.elapsedRealtime() - start)
                + " ms");
    }
  }

  private Bitmap take(RectF area) throws InterruptedException {
    if (!screenshotMode) return QuestionAccessibilityService.screenshot();
    return capture.capture(area);
  }

  // 检查局部变化而非全图平均值，避免翻页后小范围改字被大面积空白淹没。
  private void verifyImage(int id, Bitmap original, RectF area) throws InterruptedException {
    if (id != searchSequence.get()) throw new InterruptedException();
    Bitmap now = take(area);
    try {
      int w = original.getWidth(), h = original.getHeight();
      String message = "题面已变化，请重新框选当前题目";
      if (now.getWidth() != w || now.getHeight() != h) throw new IllegalStateException(message);
      int[] a = new int[w], b = new int[w], tiles = new int[(w + 31) / 32];
      int start = area.height() == 1 ? dp(30) : 0;
      for (int y = start; y < h; y += 2) {
        if (y % 32 < 2) java.util.Arrays.fill(tiles, 0);
        original.getPixels(a, 0, w, 0, y, w, 1);
        now.getPixels(b, 0, w, 0, y, w, 1);
        for (int x = 0; x < w; x += 2) {
          int m = a[x], n = b[x];
          if (Math.abs((m & 255) - (n & 255))
                      + Math.abs(((m >> 8) & 255) - ((n >> 8) & 255))
                      + Math.abs(((m >> 16) & 255) - ((n >> 16) & 255))
                  > 110
              && ++tiles[x / 32] > 6) throw new IllegalStateException(message);
        }
      }
    } finally {
      now.recycle();
    }
  }

  private void imageSearch(int id, QueryEngine task, RectF area) throws Exception {
    Bitmap frame = take(area);
    try {
      if (!screenshotMode) {
        // 学习通搜题：整屏文字识别 → 模型整理成当前题目 → 模型作答。
        String local = QuestionRecognition.local(ocr.read(frame));
        if (id != searchSequence.get()) return;
        if (local.isEmpty())
          throw new IllegalStateException("未识别到屏幕文字，请确认题目完整显示在屏幕上后重试");
        QuestionMatcher.Match match = task.lookup(local);
        if (match != null) {
          publishBankAnswer(id, local, match);
          return;
        }
        if (!task.online())
          throw new IllegalStateException("本地题库未命中，请在模型设置中启用文字模型后重试");
        String question = task.prepare(local);
        if (question.isEmpty()) throw new IllegalStateException("没有识别到题目");
        JSONObject answers = task.answer(question);
        publish(id, question, answers);
        return;
      }
      // 截图搜题：保持原流程（本地识字查库 / 视觉模型）。
      String local = "";
      if (BankStore.enabled(this) || task.vision() == null) {
        try {
          local = QuestionRecognition.local(ocr.read(frame));
        } catch (IllegalStateException e) {
          if (task.vision() == null) throw e;
        }
        if (id != searchSequence.get()) return;
        QuestionMatcher.Match match = task.lookup(local);
        if (match != null) {
          verifyImage(id, frame, area);
          publishBankAnswer(id, local, match);
          return;
        }
      }
      JSONObject target = task.vision();
      if (target == null) throw new IllegalStateException("题库未命中。可切换联网策略并在模型设置中填写截图模型。");
      JSONObject model = new JSONObject(target.toString()).put("model", Providers.visionId(target));
      verifyImage(id, frame, area);
      ModelClient.Result reply = task.newClient().answerScreenshot(model, frame, formattedPrompt());
      if (!reply.ok) throw new IllegalStateException(reply.text);
      verifyImage(id, frame, area);
      JSONObject answers = new JSONObject().put(target.optString("id"), "【AI 作答】\n" + reply.text);
      String q = AnswerFormatter.parse(reply.text).question;
      if (q.isEmpty())
        q =
            local.isEmpty()
                ? "截图搜题 · "
                    + java.text.DateFormat.getDateTimeInstance().format(new java.util.Date())
                : local;
      publish(id, q, answers);
    } finally {
      frame.recycle();
    }
  }

  private PageText readPage(int id) throws InterruptedException {
    for (int i = 0; i < 3; i++) {
      if (i > 0) Thread.sleep(180L * i);
      if (id != searchSequence.get()) throw new InterruptedException();
      PageText page = QuestionAccessibilityService.capturePage();
      if (page != null) return page;
    }
    throw new IllegalStateException("未读到页面文字，请将完整题目显示在屏幕上，或使用截图搜题");
  }

  private void textSearch(int id, QueryEngine task) throws Exception {
    PageText page = readPage(id);
    // 联网时先把当前应用的可见非密码文字交给 AI 整理，再查题库，未命中才请求作答。
    String question = task.prepare(page.text);
    if (question.isEmpty()) throw new IllegalStateException("没有读到题目");
    if (task.online()) verifyPage(id, page, question);
    QuestionMatcher.Match match = task.lookup(question);
    if (match != null) {
      verifyPage(id, page, question);
      publishBankAnswer(id, question, match);
      return;
    }
    if (!task.online()) throw new IllegalStateException("本地题库未找到唯一答案，请检查题目或配置联网模型");
    JSONObject answers = task.answer(question);
    verifyPage(id, page, question);
    publish(id, question, answers);
  }

  private void publish(int id, String question, JSONObject answers) {
    main.post(
        () -> {
          if (id != searchSequence.get()) return;
          searching = false;
          bubble.setVisibility(View.VISIBLE);
          updateBall();
          store.addHistory(question, historyAnswers(answers));
          showAnswers(question, answers);
        });
  }

  private void failSearch(int searchId, String message) {
    main.post(
        () -> {
          if (searchId != searchSequence.get()) return;
          cancelSearch();
          searching = false;
          removeView(answerView);
          warn(message);
        });
  }

  private void verifyPage(int searchId, PageText initial, String question)
      throws InterruptedException {
    PageText current = readPage(searchId);
    if (!initial.owner.equals(current.owner) || initial.window != current.window)
      throw new IllegalStateException("已切换应用或窗口，请回到题目后重新搜题");
    if (!QuestionRecognition.containsQuestion(question, current.text))
      throw new IllegalStateException("当前页未找到原题干或选项，请确认题目完整可见后重新搜题");
  }

  private void publishBankAnswer(int searchId, String question, QuestionMatcher.Match match) {
    try {
      JSONObject content =
          new JSONObject().put("answer", match.answer).put("analysis", match.explanation);
      JSONObject answers = new JSONObject().put("question_bank", "【题库答案】\n" + content);
      publish(searchId, question, answers);
    } catch (org.json.JSONException e) {
      failSearch(searchId, "无法读取题库答案");
    }
  }

  private void showAnswers(String question, JSONObject answers) {
    visibleQuestion = question;
    visibleAnswers = answers;
    if (answerHiddenForSettings) return;
    persistCurrentAnswerPosition();
    removeView(answerView);
    showAnswersView(question, answers);
    if (!searching) scheduleAutoDismiss();
  }

  private android.content.SharedPreferences answerPrefs() {
    return getSharedPreferences(AnswerSettingsActivity.PREFS, 0);
  }

  private String formattedPrompt() {
    return new AnswerOptions(answerPrefs()).prompt(store.prompt());
  }

  private JSONObject historyAnswers(JSONObject answers) {
    JSONObject result = new JSONObject();
    Iterator<String> ids = answers.keys();
    while (ids.hasNext()) {
      String id = ids.next();
      try {
        result.put(id, AnswerFormatter.history(answers.optString(id)));
      } catch (org.json.JSONException ignored) {
      }
    }
    return result;
  }

  private void scheduleAutoDismiss() {
    main.removeCallbacks(closeAnswer);
    int seconds = answerPrefs().getInt("timeout", 0);
    if (seconds > 0 && !searching && answerView != null)
      main.postDelayed(closeAnswer, seconds * 1000L);
  }

  private void copyAnswer(String value) {
    android.content.SharedPreferences p = answerPrefs();
    if (value.isEmpty() || !p.getBoolean(AnswerSettingsActivity.COPY_ON_TAP, false)) return;
    android.content.ClipboardManager clipboard =
        (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
    if (clipboard == null) return;
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("答案", value));
    if (Build.VERSION.SDK_INT < 33)
      android.widget.Toast.makeText(this, "已复制答案", android.widget.Toast.LENGTH_SHORT).show();
  }

  private LinearLayout answerToolbar(boolean enableCopy, String copyText) {
    LinearLayout header = new LinearLayout(ui());
    header.setGravity(Gravity.CENTER_VERTICAL);
    TextView title = baseAnswerText(12);
    title.setTextSize(13);
    title.setText("答案 · 拖动");
    title.setSingleLine();
    title.setEllipsize(android.text.TextUtils.TruncateAt.END);
    title.setGravity(Gravity.CENTER_VERTICAL);
    title.setContentDescription("拖动答案窗口");
    header.addView(title, new LinearLayout.LayoutParams(0, dp(40), 1));
    if (enableCopy) {
      TextView copy = baseAnswerText(12);
      copy.setTextSize(13);
      copy.setText("复制");
      copy.setGravity(Gravity.CENTER);
      copy.setContentDescription("复制答案");
      header.addView(copy, new LinearLayout.LayoutParams(dp(48), dp(40)));
      copy.setOnClickListener(v -> copyAnswer(copyText));
    }
    TextView settings = baseAnswerText(16);
    settings.setTextSize(17);
    settings.setText("⚙");
    settings.setGravity(Gravity.CENTER);
    settings.setContentDescription("答案显示设置");
    header.addView(settings, new LinearLayout.LayoutParams(dp(40), dp(40)));
    settings.setOnClickListener(
        v -> {
          answerHiddenForSettings = true;
          persistCurrentAnswerPosition();
          removeView(answerView);
          Intent intent = new Intent(this, AnswerSettingsActivity.class);
          intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
          try {
            startActivity(intent);
          } catch (RuntimeException e) {
            answerHiddenForSettings = false;
            showAnswers(visibleQuestion, visibleAnswers);
          }
        });
    TextView close = baseAnswerText(18);
    close.setTextSize(20);
    close.setText("×");
    close.setGravity(Gravity.CENTER);
    close.setContentDescription("关闭答案");
    header.addView(close, new LinearLayout.LayoutParams(dp(40), dp(40)));
    close.setOnClickListener(v -> dismissAnswers());
    return header;
  }

  private String fullName(String id) {
    if ("question_bank".equals(id)) return "本地题库";
    if ("deepseek".equals(id)) return "DeepSeek";
    if ("qwen".equals(id)) return "千问";
    if ("zhipu".equals(id)) return "智谱";
    if ("doubao".equals(id)) return "豆包";
    return Providers.label(store.models(), id);
  }

  private void showAnswersView(String question, JSONObject answers) {
    android.content.SharedPreferences p = answerPrefs();
    AnswerOptions options = new AnswerOptions(p);
    java.util.LinkedHashSet<String> lines = new java.util.LinkedHashSet<>();
    Iterator<String> ids = answers.keys();
    while (ids.hasNext()) {
      String id = ids.next();
      String raw = answers.optString(id);
      if (raw.trim().isEmpty()) continue;
      String formatted = options.render(question, options.model ? fullName(id) : "", raw);
      if (!formatted.isEmpty()) lines.add(formatted);
    }
    if (lines.isEmpty()) {
      warn("未取得有效答案，请重新搜题");
      return;
    }
    String value = android.text.TextUtils.join("\n", lines);
    String copyText =
        options.copy && options.onlyAnswer ? AnswerFormatter.display(question, answers) : value;
    int screen = getResources().getDisplayMetrics().widthPixels;
    int screenHeight = getResources().getDisplayMetrics().heightPixels;
    int limit =
        Math.min(
            screen - dp(16),
            Math.max(dp(options.toolbar ? 210 : 44), screen * p.getInt("width", 80) / 100));
    boolean columns = options.columns && lines.size() > 1 && limit >= dp(500);
    LinearLayout panel = new LinearLayout(ui());
    panel.setOrientation(LinearLayout.VERTICAL);
    panel.setBackground(roundRect(AnswerSettingsActivity.backgroundColor(p), 8));
    LinearLayout header = null;
    if (options.toolbar) {
      panel.setPadding(dp(8), dp(6), dp(8), dp(6));
      header = answerToolbar(options.copy, copyText);
      panel.addView(header, new LinearLayout.LayoutParams(-1, dp(40)));
    }

    ScrollView scroll = new ScrollView(ui());
    scroll.setVerticalScrollBarEnabled(options.toolbar);
    scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
    LinearLayout items = new LinearLayout(ui());
    items.setOrientation(columns ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
    boolean shortText =
        !options.toolbar
            && !columns
            && !options.question
            && !options.model
            && !options.source
            && !options.analysis;
    for (String line : lines) {
      TextView item = baseAnswerText(18);
      item.setText(line);
      item.setIncludeFontPadding(false);
      if (shortText) {
        item.setMinWidth(dp(42));
        item.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        item.setGravity(
            line.length() > 20 ? Gravity.START | Gravity.CENTER_VERTICAL : Gravity.CENTER);
      }
      if (options.toolbar) item.setPadding(0, 0, dp(8), dp(5));
      else item.setPadding(dp(10), dp(6), dp(10), dp(6));
      items.addView(
          item,
          columns
              ? new LinearLayout.LayoutParams(0, -2, 1)
              : new LinearLayout.LayoutParams(-1, -2));
    }
    if (!options.toolbar) items.setMinimumHeight(dp(40));
    scroll.addView(items, new FrameLayout.LayoutParams(-1, -2));
    int horizontal = panel.getPaddingLeft() + panel.getPaddingRight();
    int rule = options.toolbar || columns ? View.MeasureSpec.EXACTLY : View.MeasureSpec.AT_MOST;
    items.measure(
        View.MeasureSpec.makeMeasureSpec(Math.max(1, limit - horizontal), rule),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
    int width = Math.min(limit, horizontal + items.getMeasuredWidth());
    int height = Math.min(items.getMeasuredHeight(), Math.round(screenHeight * .42f));
    panel.addView(scroll, new LinearLayout.LayoutParams(-1, height));
    WindowManager.LayoutParams params =
        overlayParams(width, WindowManager.LayoutParams.WRAP_CONTENT);
    params.gravity = Gravity.TOP | Gravity.START;
    params.x = store.intSetting("answerSmallPosX", Math.max(0, (screen - width) / 2));
    params.y = store.intSetting("answerSmallPosY", Math.max(0, screenHeight / 2));
    if (!addWindow(panel, params)) {
      warn("答案窗口无法打开，请检查悬浮窗权限");
      return;
    }
    answerView = panel;
    answerPosition = new WindowState();
    trackKeyboard(panel, params, answerPosition);
    answerParams = params;
    answerMode = "small";
    if (header == null) {
      items.setContentDescription(value + (options.copy ? "，点按复制" : "，点按关闭"));
      items.setOnClickListener(
          v -> {
            if (options.copy) copyAnswer(copyText);
            else dismissAnswers();
          });
    }
    View handle = header == null ? items : header;
    handle.setOnTouchListener(new AnswerDragTouchListener(panel, params, answerMode));
    clampAfterLayout(panel, params, answerMode);
  }

  private void dismissAnswers() {
    searching = false;
    updateBall();
    searchSequence.incrementAndGet();
    removeView(answerView);
    visibleQuestion = null;
    visibleAnswers = null;
  }

  private final class AnswerDragTouchListener implements View.OnTouchListener {
    private final View windowView;
    private final WindowManager.LayoutParams params;
    private final String mode;
    private int startX;
    private int startY;
    private float downX;
    private float downY;
    private boolean moved;

    AnswerDragTouchListener(View windowView, WindowManager.LayoutParams params, String mode) {
      this.windowView = windowView;
      this.params = params;
      this.mode = mode;
    }

    @Override
    public boolean onTouch(View view, MotionEvent event) {
      if (answerView != windowView) return true;
      switch (event.getActionMasked()) {
        case MotionEvent.ACTION_DOWN:
          startX = params.x;
          startY = params.y;
          downX = event.getRawX();
          downY = event.getRawY();
          moved = false;
          return true;
        case MotionEvent.ACTION_MOVE:
          int dx = Math.round(event.getRawX() - downX);
          int dy = Math.round(event.getRawY() - downY);
          int slop = android.view.ViewConfiguration.get(OverlayService.this).getScaledTouchSlop();
          if (Math.abs(dx) > slop || Math.abs(dy) > slop) moved = true;
          if (moved) {
            params.x = startX + dx;
            params.y = startY + dy;
            clampPosition(windowView, params);
            params.y = answerPosition.drag(params.y, windowView.getHeight(), dp(8));
            updateLayout(windowView, params);
          }
          return true;
        case MotionEvent.ACTION_UP:
        case MotionEvent.ACTION_CANCEL:
          if (moved) store.saveAnswerPosition(mode, params.x, answerPosition.preferred(params.y));
          else if (event.getActionMasked() == MotionEvent.ACTION_UP && view.isClickable())
            view.performClick();
          return true;
        default:
          return true;
      }
    }
  }

  private void clampAfterLayout(View view, WindowManager.LayoutParams params, String mode) {
    view.post(
        () -> {
          if (answerView != view) return;
          clampPosition(view, params);
          try {
            windowManager.updateViewLayout(view, params);
          } catch (Exception ignored) {
          }
          store.saveAnswerPosition(mode, params.x, answerPosition.preferred(params.y));
        });
  }

  private void clampPosition(View view, WindowManager.LayoutParams params) {
    int width = params.width > 0 ? params.width : view.getWidth();
    int height = params.height > 0 ? params.height : view.getHeight();
    int edge = dp(8);
    int screenWidth = getResources().getDisplayMetrics().widthPixels;
    int screenHeight = getResources().getDisplayMetrics().heightPixels;
    int top = edge, left = edge, right = edge, bottom = edge;
    if (Build.VERSION.SDK_INT >= 30 && view == bubble && host != null) {
      android.graphics.Rect bounds = new android.graphics.Rect();
      int[] safe = new int[4];
      if (host.safeArea(bounds, safe)) {
        screenWidth = Math.min(screenWidth, bounds.width());
        screenHeight = Math.min(screenHeight, bounds.height());
        top += safe[0];
        left += safe[1];
        right += safe[2];
        bottom += safe[3];
      }
    }
    params.x = WindowState.within(params.x, screenWidth, width, left, right);
    params.y = WindowState.within(params.y, screenHeight, height, top, bottom);
  }

  private void persistCurrentAnswerPosition() {
    if (answerParams != null && answerMode != null) {
      store.saveAnswerPosition(
          answerMode, answerParams.x, answerPosition.preferred(answerParams.y));
    }
  }

  private TextView baseAnswerText(int size) {
    TextView text = new TextView(ui());
    android.content.SharedPreferences p = answerPrefs();
    text.setTextSize(p.getInt("font", size));
    text.setLineSpacing(0, p.getInt("spacing", 115) / 100f);
    text.setTextColor(
        parseColor(
            p.getString("color", store.stringSetting("answerTextColor", "#D4AF37")),
            Color.rgb(212, 175, 55)));
    text.setAlpha(store.intSetting("answerAlpha", 100) / 100f);
    AnswerSettingsActivity.applyShadow(text);
    return text;
  }

  private int parseColor(String value, int fallback) {
    try {
      return Color.parseColor(value);
    } catch (Exception ignored) {
      return fallback;
    }
  }

  private void vibrate() {
    if (!store.boolSetting("vibrationEnabled", true)) return;
    Vibrator vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
    if (vibrator == null || !vibrator.hasVibrator()) return;
    int duration = store.intSetting("vibrationDuration", 30);
    if (Build.VERSION.SDK_INT >= 26)
      vibrator.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE));
    else vibrator.vibrate(duration);
  }

  private WindowManager.LayoutParams overlayParams(int width, int height) {
    int type =
        host != null
            ? host.windowType()
            : Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    return new WindowManager.LayoutParams(
        width,
        height,
        type,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT);
  }

  private GradientDrawable circle(int color) {
    GradientDrawable drawable = new GradientDrawable();
    drawable.setColor(color);
    drawable.setShape(GradientDrawable.OVAL);
    return drawable;
  }

  private GradientDrawable roundRect(int color, int radius) {
    GradientDrawable drawable = new GradientDrawable();
    drawable.setColor(color);
    drawable.setCornerRadius(dp(radius));
    return drawable;
  }

  private void removeView(View view) {
    if (view == null || windowManager == null) return;
    if (view == bubble && ballListener != null) {
      main.removeCallbacks(repair);
      view.removeOnAttachStateChangeListener(ballListener);
      ballListener = null;
    }
    try {
      windowManager.removeView(view);
    } catch (Exception ignored) {
    }
    if (view == answerView) {
      main.removeCallbacks(closeAnswer);
      answerView = null;
      answerParams = null;
      answerMode = null;
    }
  }

  private void createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= 26) {
      NotificationChannel channel =
          new NotificationChannel(CHANNEL_ID, "悬浮搜题服务", NotificationManager.IMPORTANCE_LOW);
      getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }
  }

  private Notification buildNotification() {
    Notification.Builder builder =
        Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(this, CHANNEL_ID)
            : new Notification.Builder(this);
    return builder
        .setContentTitle("学不通正在运行")
        .setContentText("点击悬浮球读取当前题目")
        .setSmallIcon(android.R.drawable.ic_menu_search)
        .setOngoing(true)
        .build();
  }

  private int dp(int value) {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }
}
