package com.xuebutong.app.bank;

import android.app.*;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public final class BankActivity extends Activity {
  private final ExecutorService io = Executors.newSingleThreadExecutor();
  private final int pageSize = 40;
  private BankStore db;
  private EditText search;
  private LinearLayout list;
  private TextView status, prev, next;
  private ScrollView scroll;
  private int offset, seq;
  private int ink = 0xff22242e,
      muted = 0xff656977,
      red = 0xffb82637,
      surface = 0xffffffff,
      bg = 0xfff6f6f8;

  private int dp(int x) {
    return Math.round(getResources().getDisplayMetrics().density * x);
  }

  private GradientDrawable fill(int color) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(dp(14));
    return g;
  }

  private LinearLayout box(boolean vertical) {
    LinearLayout b = new LinearLayout(this);
    b.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
    b.setGravity(Gravity.CENTER_VERTICAL);
    return b;
  }

  private TextView text(String s, int color, int size) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextColor(color);
    t.setTextSize(size);
    t.setGravity(Gravity.CENTER_VERTICAL);
    return t;
  }

  private TextView button(String label, Runnable callback) {
    TextView t = text(label, red, 14);
    t.setGravity(Gravity.CENTER);
    t.setMinHeight(dp(46));
    t.setOnClickListener(v -> callback.run());
    return t;
  }

  private void cell(LinearLayout b, View v) {
    b.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
  }

  @Override
  public void onCreate(Bundle state) {
    if ((getResources().getConfiguration().uiMode & 48) == 32)
      setTheme(android.R.style.Theme_Material_NoActionBar);
    super.onCreate(state);
    db = new BankStore(this);
    boolean dark = (getResources().getConfiguration().uiMode & 48) == 32;
    if (dark) {
      ink = 0xffeff0f5;
      muted = 0xffb4b5c1;
      bg = 0xff15161a;
      surface = 0xff222328;
      red = 0xffff8590;
    }
    getWindow().setStatusBarColor(bg);
    getWindow().setNavigationBarColor(bg);
    getWindow()
        .getDecorView()
        .setSystemUiVisibility(
            dark
                ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | (android.os.Build.VERSION.SDK_INT >= 26
                        ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                        : 0));
    LinearLayout root = box(true);
    root.setPadding(dp(18), dp(8), dp(18), dp(6));
    root.setBackgroundColor(bg);
    LinearLayout top = box(false);
    TextView title = text("‹  本地题库", ink, 23);
    title.setTypeface(null, android.graphics.Typeface.BOLD);
    title.setOnClickListener(v -> finish());
    title.setMinHeight(dp(52));
    cell(top, title);
    Switch enabled = new Switch(this);
    enabled.setText("优先查库  ");
    enabled.setTextColor(muted);
    enabled.setTextSize(13);
    enabled.setChecked(BankStore.enabled(this));
    enabled.setOnCheckedChangeListener((v, on) -> BankStore.setEnabled(this, on));
    top.addView(enabled);
    root.addView(top);
    LinearLayout row = box(false);
    row.setBackground(fill(surface));
    cell(row, button("导入", () -> file(102)));
    cell(row, button("导出", () -> file(103)));
    cell(row, button("模板", this::template));
    TextView add = button("＋ 新建", () -> edit(null));
    add.setBackground(fill(0xffbf2637));
    add.setTextColor(-1);
    cell(row, add);
    root.addView(row);
    LinearLayout tools = box(false);
    tools.setPadding(0, dp(12), 0, dp(8));
    search = new EditText(this);
    search.setTextColor(ink);
    search.setHintTextColor(muted);
    search.setHint("输入题目关键词");
    search.setTextSize(15);
    search.setSingleLine();
    search.setBackground(fill(surface));
    search.setPadding(dp(14), dp(12), dp(14), dp(12));
    search.setImeOptions(3);
    search.setOnEditorActionListener(
        (v, id, e) -> {
          first();
          return true;
        });
    cell(tools, search);
    tools.addView(button("搜索", this::first), dp(56), -2);
    root.addView(tools);
    scroll = new ScrollView(this);
    list = box(true);
    scroll.addView(list);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout foot = box(false);
    prev =
        button(
            "上一页",
            () -> {
              offset = Math.max(0, offset - pageSize);
              refresh();
            });
    next =
        button(
            "下一页",
            () -> {
              offset += pageSize;
              refresh();
            });
    status = text("", muted, 13);
    status.setGravity(Gravity.CENTER);
    foot.addView(prev, dp(64), -2);
    cell(foot, status);
    foot.addView(next, dp(64), -2);
    root.addView(foot);
    setContentView(root);
    refresh();
  }

  interface Job {
    void run() throws Exception;
  }

  private void task(Job action) {
    io.execute(
        () -> {
          try {
            action.run();
          } catch (Exception ex) {
            ui(() -> alert("操作未完成", ex.getMessage() == null ? "请检查文件和剩余空间" : ex.getMessage()));
          }
        });
  }

  private void ui(Runnable r) {
    runOnUiThread(
        () -> {
          if (!isFinishing() && !isDestroyed()) r.run();
        });
  }

  private void alert(String title, String msg) {
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage(msg)
        .setPositiveButton("知道了", null)
        .show();
  }

  @Override
  public void onDestroy() {
    io.execute(db::close);
    io.shutdown();
    super.onDestroy();
  }

  private void first() {
    offset = 0;
    refresh();
  }

  private void refresh() {
    String q = search.getText().toString().trim();
    int start = offset, id = ++seq;
    prev.setEnabled(false);
    next.setEnabled(false);
    status.setText("正在读取…");
    task(
        () -> {
          int count = db.count(q);
          List<BankStore.Row> rows = db.list(q, start, pageSize);
          ui(
              () -> {
                if (id != seq) return;
                if (rows.isEmpty() && start > 0) {
                  first();
                  return;
                }
                list.removeAllViews();
                scroll.scrollTo(0, 0);
                status.setText(
                    count == 0
                        ? "0 道题"
                        : (start + 1) + "–" + (start + rows.size()) + "   /   " + count + " 道");
                prev.setEnabled(start > 0);
                next.setEnabled(start + rows.size() < count);
                for (View v : new View[] {prev, next}) v.setAlpha(v.isEnabled() ? 1f : .35f);
                if (rows.isEmpty()) {
                  TextView empty =
                      text(
                          q.isEmpty()
                              ? "题库还是空的\n\n导入 Excel 表格，或新建第一道题。\n点击「模板」查看填写示例。"
                              : "没有匹配的题目，试试更短的关键词。",
                          muted,
                          15);
                  empty.setGravity(Gravity.CENTER);
                  empty.setPadding(0, dp(72), 0, 0);
                  list.addView(empty);
                }
                for (BankStore.Row r : rows) {
                  LinearLayout card = box(true);
                  card.setBackground(fill(surface));
                  card.setPadding(dp(16), dp(13), dp(16), dp(14));
                  TextView stem = text(r.data[1], ink, 16);
                  stem.setMaxLines(3);
                  TextView meta = text(r.data[0] + "    ·    " + r.data[10], red, 13);
                  meta.setMaxLines(2);
                  meta.setPadding(0, dp(6), 0, 0);
                  card.addView(stem);
                  card.addView(meta);
                  LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
                  p.bottomMargin = dp(9);
                  list.addView(card, p);
                  card.setOnClickListener(v -> edit(r));
                }
              });
        });
  }

  private void edit(BankStore.Row r) {
    LinearLayout form = box(true);
    form.setPadding(dp(20), dp(6), dp(20), dp(10));
    EditText[] fields = new EditText[12];
    for (int i = 0; i < 12; i++) {
      EditText e = new EditText(this);
      e.setTextSize(15);
      e.setHint(i == 0 ? "单选题 / 多选题 / 判断题 / 简答题 / 填空题" : BankStore.HEADER[i]);
      if (r != null) e.setText(r.data[i]);
      else if (i == 0) e.setText("单选题");
      fields[i] = e;
      form.addView(e);
    }
    ScrollView sc = new ScrollView(this);
    sc.addView(form);
    AlertDialog d =
        new AlertDialog.Builder(this)
            .setTitle(r == null ? "新建题目" : "查看与编辑")
            .setView(sc)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存", null)
            .setNeutralButton(
                r == null ? null : "删除",
                (a, b) ->
                    new AlertDialog.Builder(this)
                        .setMessage("删除这道题？")
                        .setNegativeButton("取消", null)
                        .setPositiveButton(
                            "删除",
                            (x, y) ->
                                task(
                                    () -> {
                                      db.delete(r.id);
                                      ui(this::refresh);
                                    }))
                        .show())
            .show();
    d.getButton(-1)
        .setOnClickListener(
            v -> {
              String[] data = new String[12];
              for (int i = 0; i < 12; i++) data[i] = fields[i].getText().toString().trim();
              String e = BankStore.validate(data);
              if (!e.isEmpty()) {
                alert("请检查填写内容", e);
                return;
              }
              task(
                  () -> {
                    db.save(r == null ? 0 : r.id, data);
                    ui(
                        () -> {
                          d.dismiss();
                          refresh();
                        });
                  });
            });
  }

  private void template() {
    new AlertDialog.Builder(this)
        .setTitle("Excel 题库模板")
        .setMessage(
            "工作表名为「题库」，支持旧版 8 列及新版 12 列。\\n\\n单选题示例\\n题目  地球围绕什么运行？\\n选项 A  月球    选项 B  太阳\\n正确答案  B\\n\\n选择题按 A–H 连续填写，多选答案如 AC。判断、填空、简答题直接填答案。仅使用纯文本，不支持公式。单次最多 1 万题。"
                .replace("\\n", "\n"))
        .setNegativeButton("关闭", null)
        .setPositiveButton("导出空模板", (d, w) -> file(101))
        .show();
  }

  private void file(int id) {
    Intent i =
        new Intent(id == 102 ? Intent.ACTION_OPEN_DOCUMENT : Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    if (id != 102) i.putExtra(Intent.EXTRA_TITLE, id == 101 ? "学不通-题库模板.xlsx" : "学不通-全部题库.xlsx");
    try {
      startActivityForResult(i, id);
    } catch (ActivityNotFoundException ex) {
      alert("无法打开文件", "请安装系统文件管理器");
    }
  }

  @Override
  protected void onActivityResult(int id, int result, Intent data) {
    super.onActivityResult(id, result, data);
    if (result != RESULT_OK || data == null || data.getData() == null) return;
    android.net.Uri uri = data.getData();
    if (id == 102) {
      status.setText("正在校验表格…");
      task(
          () -> {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
              BankStore.Plan p = db.preview(BankWorkbook.read(in));
              ui(
                  () -> {
                    refresh();
                    AlertDialog.Builder d =
                        new AlertDialog.Builder(this)
                            .setTitle("导入预览")
                            .setMessage(
                                "新增 "
                                    + p.add.size()
                                    + " 道，跳过重复 "
                                    + p.skipped
                                    + " 道，问题 "
                                    + p.errors
                                    + " 处。"
                                    + p.notes
                                    + (p.errors > 0 ? "\n请修正后重新导入，题库尚未更改。" : ""))
                            .setNegativeButton("关闭", null);
                    if (p.errors == 0 && !p.add.isEmpty())
                      d.setPositiveButton(
                          "确认导入",
                          (a, b) -> {
                            status.setText("正在写入…");
                            task(
                                () -> {
                                  db.insertAll(p.add);
                                  ui(this::first);
                                });
                          });
                    d.show();
                  });
            }
          });
    } else
      task(
          () -> {
            try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
              BankWorkbook.write(out, id == 101 ? null : db);
            }
            ui(() -> Toast.makeText(this, "导出完成", Toast.LENGTH_SHORT).show());
          });
  }
}
