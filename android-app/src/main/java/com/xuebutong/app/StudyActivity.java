package com.xuebutong.app;

import android.app.*;
import android.content.*;
import android.content.ClipboardManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import com.xuebutong.app.answer.*;
import com.xuebutong.app.bank.QuestionMatcher;
import com.xuebutong.app.data.*;
import com.xuebutong.app.net.*;
import java.util.Iterator;
import java.util.concurrent.*;
import org.json.JSONObject;

/** 仅使用用户在本页提供的内容，不依赖悬浮窗、读屏或屏幕共享。 */
public final class StudyActivity extends Activity {
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private int serial;
  private Future<?> job;
  private QueryEngine active;
  private boolean busy;
  private AppStore store;
  private ScrollView scroll;
  private EditText input;
  private Button pick, go, copy;
  private LinearLayout result;
  private TextView status, answer, title;
  private int bg, paper, ink, muted, red, pale, line;

  private int dp(int v) {
    return Math.round(getResources().getDisplayMetrics().density * v);
  }

  private GradientDrawable shape(int color, int radius, int stroke) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(dp(radius));
    if (stroke != 0) g.setStroke(dp(1), stroke);
    return g;
  }

  private LinearLayout box(boolean row) {
    LinearLayout layout = new LinearLayout(this);
    layout.setOrientation(row ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
    if (row) layout.setGravity(Gravity.CENTER_VERTICAL);
    return layout;
  }

  private void add(LinearLayout body, View child, int top) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.topMargin = dp(top);
    body.addView(child, p);
  }

  private LinearLayout.LayoutParams weight(int height) {
    return new LinearLayout.LayoutParams(0, height < 0 ? -2 : dp(height), 1f);
  }

  private TextView label(String s, int size, int color, boolean bold) {
    TextView v = new TextView(this);
    v.setText(s);
    v.setTextSize(size);
    v.setTextColor(color);
    if (bold) v.setTypeface(null, Typeface.BOLD);
    v.setLineSpacing(dp(3), 1);
    return v;
  }

  private Button button(String s, int fg, int color, Runnable click) {
    Button v = new Button(this);
    v.setText(s);
    v.setTextSize(15);
    v.setTypeface(null, Typeface.BOLD);
    v.setAllCaps(false);
    v.setMinWidth(0);
    v.setMinimumWidth(0);
    v.setPadding(dp(8), 0, dp(8), 0);
    v.setTextColor(fg);
    v.setBackground(
        new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x24000000), shape(color, 14, 0), null));
    v.setStateListAnimator(null);
    v.setOnClickListener(b -> click.run());
    return v;
  }

  @Override
  protected void onCreate(Bundle state) {
    boolean dark = (getResources().getConfiguration().uiMode & 48) == 32;
    if (dark) setTheme(android.R.style.Theme_Material_NoActionBar);
    super.onCreate(state);
    store = new AppStore(this);
    bg = dark ? 0xff141519 : 0xfff8f8fa;
    paper = dark ? 0xff212228 : Color.WHITE;
    ink = dark ? 0xfff7f7fc : 0xff242330;
    muted = dark ? 0xffb0b2bd : 0xff706d7c;
    red = dark ? 0xffff9397 : 0xffb62434;
    pale = dark ? 0xff422831 : 0xfffbe9eb;
    line = dark ? 0xff393944 : 0xffe9e6ec;
    getWindow().setStatusBarColor(bg);
    getWindow().setNavigationBarColor(bg);
    if (!dark)
      getWindow()
          .getDecorView()
          .setSystemUiVisibility(
              View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                  | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
    scroll = new ScrollView(this);
    scroll.setBackgroundColor(bg);
    LinearLayout root = box(false);
    root.setPadding(dp(18), dp(10), dp(18), dp(32));
    root.setFocusableInTouchMode(true);
    scroll.addView(root);
    LinearLayout bar = box(true);
    bar.addView(button("‹ 返回", red, bg, this::finish), dp(68), dp(48));
    TextView heading = label("应用内搜题", 19, ink, true);
    heading.setGravity(Gravity.CENTER);
    bar.addView(heading, weight(-1));
    bar.addView(
        button(
            "清空",
            red,
            bg,
            () -> {
              cancel();
              input.setText("");
              result.setVisibility(View.GONE);
              status.setText(hint());
            }),
        dp(68),
        dp(48));
    add(root, bar, 0);
    LinearLayout card = box(false);
    card.setBackground(shape(paper, 18, line));
    card.setPadding(dp(16), dp(16), dp(16), dp(16));
    add(root, card, 15);
    add(card, label("题目", 17, ink, true), 0);
    input = new EditText(this);
    input.setHint("输入或粘贴一道题，选择题请带上全部选项。\n也可以从图片中提取文字。");
    input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    input.setMinLines(6);
    input.setMaxLines(12);
    input.setGravity(Gravity.START | Gravity.TOP);
    input.setTextSize(16);
    input.setTextColor(ink);
    input.setHintTextColor(muted);
    input.setBackgroundColor(Color.TRANSPARENT);
    input.setPadding(0, dp(8), 0, dp(10));
    input.setLineSpacing(dp(4), 1);
    input.setSaveEnabled(false);
    if (Build.VERSION.SDK_INT >= 26) input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    input.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence t, int start, int count, int after) {}

          public void onTextChanged(CharSequence t, int start, int before, int count) {}

          public void afterTextChanged(Editable t) {
            if (busy) cancel();
            result.setVisibility(View.GONE);
            status.setText(hint());
          }
        });
    add(card, input, 6);
    LinearLayout actions = box(true);
    pick = button("选图识字", red, pale, this::choose);
    go =
        button(
            "查找答案",
            Color.WHITE,
            0xffbf283a,
            () -> {
              if (busy) {
                cancel();
                status.setText("已取消本次操作");
              } else search();
            });
    actions.addView(pick, weight(48));
    actions.addView(new Space(this), dp(12), 1);
    actions.addView(go, weight(48));
    add(card, actions, 10);
    status = label(hint(), 13, muted, false);
    status.setPadding(dp(4), 0, dp(4), 0);
    add(root, status, 12);
    result = box(false);
    result.setPadding(dp(16), dp(8), dp(16), dp(16));
    result.setBackground(shape(paper, 18, line));
    LinearLayout row = box(true);
    title = label("", 16, ink, true);
    row.addView(title, weight(-1));
    copy =
        button(
            "复制",
            red,
            paper,
            () -> {
              getSystemService(ClipboardManager.class)
                  .setPrimaryClip(ClipData.newPlainText("答案", answer.getText()));
              Toast.makeText(this, "已复制答案", Toast.LENGTH_SHORT).show();
            });
    row.addView(copy, dp(64), dp(48));
    add(result, row, 0);
    answer = label("", 17, ink, false);
    answer.setTextIsSelectable(true);
    add(result, answer, 4);
    result.setVisibility(View.GONE);
    add(root, result, 12);
    setContentView(scroll);
    root.requestFocus();
  }

  private String hint() {
    return "图片仅在本机识字。联网前会请你确认发送的文字。本页不保存搜题记录。";
  }

  private void choose() {
    Intent open =
        new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .setType("image/*")
            .addCategory(Intent.CATEGORY_OPENABLE);
    open.putExtra(Intent.EXTRA_LOCAL_ONLY, true);
    try {
      startActivityForResult(open, 71);
    } catch (ActivityNotFoundException e) {
      status.setText("无法打开文件选择器，请直接粘贴文字。");
    }
  }

  @Override
  protected void onActivityResult(int request, int code, Intent data) {
    super.onActivityResult(request, code, data);
    if (request != 71 || code != RESULT_OK || data == null || data.getData() == null) return;
    android.net.Uri uri = data.getData();
    int id = begin("正在本机识别图片…");
    job =
        worker.submit(
            () -> {
              try {
                String text = StudyImage.recognize(getApplicationContext(), uri);
                if (text.isEmpty()) throw new IllegalArgumentException("没有识别到文字，请换一张清晰的图片");
                show(
                    id,
                    () -> {
                      if (input.length() == 0) insert(text);
                      else
                        new AlertDialog.Builder(this)
                            .setTitle("已提取图片文字")
                            .setMessage(text)
                            .setNeutralButton("追加", (d, w) -> insert(input.getText() + "\n" + text))
                            .setNegativeButton("取消", (d, w) -> status.setText(hint()))
                            .setPositiveButton("替换", (d, w) -> insert(text))
                            .setOnCancelListener(d -> status.setText(hint()))
                            .show();
                    });
              } catch (Exception | OutOfMemoryError e) {
                fail(
                    id,
                    e instanceof IllegalArgumentException
                        ? e.getMessage()
                        : "图片识别失败，请先裁剪到一道题或输入文字。");
              }
            });
  }

  private void insert(String text) {
    input.setText(text);
    input.setSelection(text.length());
    status.setText("已在本机识字。请核对题干、符号和选项，再点「查找答案」。");
  }

  private int begin(String msg) {
    result.setVisibility(View.GONE);
    setBusy(true);
    status.setText(msg);
    return ++serial;
  }

  private void setBusy(boolean b) {
    busy = b;
    go.setText(b ? "取消" : "查找答案");
    pick.setEnabled(!b);
    pick.setAlpha(b ? .55f : 1);
  }

  private void show(int id, Runnable work) {
    runOnUiThread(
        () -> {
          if (id != serial || isFinishing() || isDestroyed()) return;
          setBusy(false);
          work.run();
        });
  }

  private void cancel() {
    ++serial;
    if (active != null) active.cancel();
    if (job != null) job.cancel(true);
    active = null;
    setBusy(false);
  }

  private void fail(int id, String msg) {
    show(
        id,
        () -> {
          if (active != null) active.finish();
          active = null;
          status.setText(msg);
        });
  }

  private void search() {
    String q = input.getText().toString().trim();
    if (q.length() < 2 || q.length() > 6000) {
      status.setText("请输入 2 至 6000 字的完整题目。");
      return;
    }
    getSystemService(android.view.inputmethod.InputMethodManager.class)
        .hideSoftInputFromWindow(input.getWindowToken(), 0);
    AnswerOptions options =
        new AnswerOptions(getSharedPreferences(AnswerSettingsActivity.PREFS, 0));
    int id = begin("正在本机查找…");
    QueryEngine task =
        new QueryEngine(getApplicationContext(), store, options.prompt(store.prompt()));
    active = task;
    job =
        worker.submit(
            () -> {
              try {
                QuestionMatcher.Match match =
                    !task.online()
                            || com.xuebutong.app.bank.BankStore.enabled(getApplicationContext())
                        ? task.lookup(q)
                        : null;
                if (match != null) {
                  task.finish();
                  String detail =
                      match.explanation == null || match.explanation.trim().isEmpty()
                          ? ""
                          : "\n\n解析\n" + match.explanation;
                  present(id, "本地题库", match.answer + detail, "已在本机找到匹配题目。");
                } else if (!task.online()) {
                  fail(id, "本地题库未找到唯一答案。请核对题目或在首页配置模型和联网策略。");
                } else {
                  String recipients = task.recipients();
                  show(
                      id,
                      () -> {
                        status.setText("等待确认联网");
                        new AlertDialog.Builder(this)
                            .setTitle("发送题目文字给模型？")
                            .setMessage(
                                "仅发送本页题目文字及作答指令，可能产生费用。请先移除个人信息。\n\n" + recipients + "\n\n" + q)
                            .setNegativeButton(
                                "取消",
                                (d, w) -> {
                                  cancel();
                                  status.setText("已取消，未发送题目。");
                                })
                            .setOnCancelListener(
                                d -> {
                                  cancel();
                                  status.setText("已取消，未发送题目。");
                                })
                            .setPositiveButton("确认发送", (d, w) -> send(id, q, task))
                            .show();
                      });
                }
              } catch (Exception e) {
                fail(id, "请检查本地题库或模型配置后重试。");
              }
            });
  }

  private void send(int id, String q, QueryEngine task) {
    if (serial != id || active != task || !q.equals(input.getText().toString().trim())) return;
    status.setText("正在等待模型返回…");
    setBusy(true);
    job =
        worker.submit(
            () -> {
              try {
                JSONObject answers = task.answer(q);
                StringBuilder text = new StringBuilder();
                Iterator<String> keys = answers.keys();
                while (keys.hasNext()) {
                  String key = keys.next();
                  AnswerFormatter.Parts p = AnswerFormatter.parse(answers.optString(key));
                  if (text.length() > 0) text.append("\n\n");
                  text.append(Providers.label(store.models(), key)).append("\n").append(p.answer);
                  if (!p.analysis.isEmpty()) text.append("\n\n解析\n").append(p.analysis);
                }
                present(id, "参考答案", text.toString(), "模型生成的内容可能有误，请核对。");
              } catch (Exception e) {
                fail(id, "模型请求失败，请检查网络及模型设置。");
              } finally {
                task.finish();
              }
            });
  }

  private void present(int id, String source, String text, String msg) {
    show(
        id,
        () -> {
          active = null;
          title.setText(source);
          answer.setText(text);
          status.setText(msg);
          result.setVisibility(View.VISIBLE);
          scroll.post(
              () -> {
                if (id == serial) scroll.smoothScrollTo(0, result.getTop());
              });
        });
  }

  @Override
  protected void onDestroy() {
    cancel();
    worker.shutdownNow();
    super.onDestroy();
  }
}
