package com.xuebutong.app.overlay;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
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

  private final Handler main = new Handler(Looper.getMainLooper());
  private final ExecutorService workers = Executors.newFixedThreadPool(2);
  private final AtomicInteger searchSequence = new AtomicInteger();
  private WindowManager windowManager;
  private FrameLayout bubble;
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
    store = new AppStore(this);
    createNotificationChannel();
    screenshotMode = "shot".equals(AppStore.captureMode(this));
    if (Build.VERSION.SDK_INT >= 34)
      startForeground(
          NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
    else startForeground(NOTIFICATION_ID, buildNotification());
    if (screenshotMode) {
      capture =
          new ScreenCapture(
              this,
              () -> {
                cancelSearch();
                stopSelf();
              });
      ocr = new LocalOcr(this);
    }
    showBubble();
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
    running = false;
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
    super.onDestroy();
  }

  @Override
  public IBinder onBind(Intent intent) {
    return null;
  }

  private void showBubble() {
    windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
    int touchSize = dp(store.intSetting("floatSize", 28));
    int dotSize = Math.max(dp(8), Math.round(touchSize * .36f));
    int alpha = Math.round(store.intSetting("floatAlpha", 100) * 2.55f);
    int configuredColor =
        parseColor(store.stringSetting("floatColor", "#D4AF37"), Color.rgb(212, 175, 55));

    bubble = new FrameLayout(this);
    TextView dot = new TextView(this);
    dot.setBackground(
        circle(
            Color.argb(
                alpha,
                Color.red(configuredColor),
                Color.green(configuredColor),
                Color.blue(configuredColor))));
    FrameLayout.LayoutParams dotParams =
        new FrameLayout.LayoutParams(dotSize, dotSize, Gravity.CENTER);
    bubble.addView(dot, dotParams);
    indicator = new TextView(this);
    indicator.setText("!");
    indicator.setTextColor(Color.WHITE);
    indicator.setGravity(Gravity.CENTER);
    indicator.setTextSize(16);
    indicator.setBackground(circle(0xffb44e26));
    bubble.addView(indicator, new FrameLayout.LayoutParams(touchSize, touchSize, Gravity.CENTER));
    spinner = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
    bubble.addView(spinner, new FrameLayout.LayoutParams(touchSize, touchSize, Gravity.CENTER));
    updateBall();

    bubbleParams = overlayParams(touchSize, touchSize);
    bubbleParams.gravity = Gravity.TOP | Gravity.START;
    bubbleParams.x = store.intSetting("floatPosX", dp(16));
    bubbleParams.y =
        store.intSetting(
            "floatPosY", getResources().getDisplayMetrics().heightPixels - touchSize - dp(120));
    clampPosition(bubble, bubbleParams);
    windowManager.addView(bubble, bubbleParams);
    bubble.setOnTouchListener(new BubbleTouchListener());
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
            windowManager.updateViewLayout(bubble, bubbleParams);
          }
          return true;
        case MotionEvent.ACTION_UP:
        case MotionEvent.ACTION_CANCEL:
          if (moved) store.saveBubblePosition(bubbleParams.x, bubbleParams.y);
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
    ScrollView content = new ScrollView(this);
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
    windowManager.addView(content, p);
    answerView = content;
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
    if (bubble != null) reloadAppearance();
  }

  private void startSearch() {
    searching = true;
    int id = searchSequence.incrementAndGet();
    updateBall();
    QueryEngine task = new QueryEngine(this, store, formattedPrompt());
    engine = task;
    if (!screenshotMode) {
      workers.execute(() -> runSearch(id, task, null));
      return;
    }
    if (!store.boolSetting("select_area", true)) {
      workers.execute(() -> runSearch(id, task, new RectF(0, 0, 1, 1)));
      return;
    }
    bubble.setVisibility(View.INVISIBLE);
    picker =
        new AreaPicker(
            this,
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
    windowManager.addView(picker, layout);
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
            (area == null ? "文字" : "截图")
                + " · "
                + (android.os.SystemClock.elapsedRealtime() - start)
                + " ms");
    }
  }

  private Bitmap take(RectF area) throws InterruptedException {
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
    LinearLayout header = new LinearLayout(this);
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
    LinearLayout panel = new LinearLayout(this);
    panel.setOrientation(LinearLayout.VERTICAL);
    panel.setBackground(roundRect(AnswerSettingsActivity.backgroundColor(p), 8));
    LinearLayout header = null;
    if (options.toolbar) {
      panel.setPadding(dp(8), dp(6), dp(8), dp(6));
      header = answerToolbar(options.copy, copyText);
      panel.addView(header, new LinearLayout.LayoutParams(-1, dp(40)));
    }

    ScrollView scroll = new ScrollView(this);
    scroll.setVerticalScrollBarEnabled(options.toolbar);
    scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
    LinearLayout items = new LinearLayout(this);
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
    windowManager.addView(panel, params);
    answerView = panel;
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
            try {
              windowManager.updateViewLayout(windowView, params);
            } catch (Exception ignored) {
            }
          }
          return true;
        case MotionEvent.ACTION_UP:
        case MotionEvent.ACTION_CANCEL:
          if (moved) store.saveAnswerPosition(mode, params.x, params.y);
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
          store.saveAnswerPosition(mode, params.x, params.y);
        });
  }

  private void clampPosition(View view, WindowManager.LayoutParams params) {
    int width = params.width > 0 ? params.width : view.getWidth();
    int height = params.height > 0 ? params.height : view.getHeight();
    int edge = dp(8);
    int screenWidth = getResources().getDisplayMetrics().widthPixels;
    int screenHeight = getResources().getDisplayMetrics().heightPixels;
    int maxX = Math.max(edge, screenWidth - Math.max(1, width) - edge);
    int maxY = Math.max(edge, screenHeight - Math.max(1, height) - edge);
    params.x = Math.max(edge, Math.min(maxX, params.x));
    params.y = Math.max(edge, Math.min(maxY, params.y));
  }

  private void persistCurrentAnswerPosition() {
    if (answerParams != null && answerMode != null) {
      store.saveAnswerPosition(answerMode, answerParams.x, answerParams.y);
    }
  }

  private TextView baseAnswerText(int size) {
    TextView text = new TextView(this);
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
        Build.VERSION.SDK_INT >= 26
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
