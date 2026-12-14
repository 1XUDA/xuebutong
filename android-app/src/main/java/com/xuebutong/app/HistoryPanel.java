package com.xuebutong.app;

import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.xuebutong.app.data.Providers;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

final class HistoryPanel {
  private final MainActivity host;
  private int historyFilter;

  HistoryPanel(MainActivity host) {
    this.host = host;
  }

  void showHistory() {
    LinearLayout shell = host.vertical();
    shell.setPadding(host.dp(18), host.dp(16), host.dp(18), host.dp(14));
    shell.setBackground(host.roundRect(host.SURFACE, 8));

    LinearLayout header = host.horizontal();
    header.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout heading = host.vertical();
    TextView title = host.text("搜索历史", 20, host.INK);
    title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    TextView count = host.text("", 11, host.MUTED);
    heading.addView(title, host.matchWrap());
    heading.addView(count, host.margins(host.matchWrap(), 0, host.dp(2), 0, 0));
    header.addView(
        heading, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    Button clear = host.transparentButton("清空", host.RED);
    header.addView(clear, new LinearLayout.LayoutParams(host.dp(64), host.dp(44)));
    ImageButton close =
        host.iconButton(android.R.drawable.ic_menu_close_clear_cancel, host.MUTED, "关闭历史");
    header.addView(close, new LinearLayout.LayoutParams(host.dp(44), host.dp(44)));
    shell.addView(header, host.matchWrap());
    shell.addView(
        host.divider(), host.margins(host.dividerParams(), 0, host.dp(10), 0, host.dp(8)));

    ScrollView scroll = new ScrollView(host);
    scroll.setFillViewport(true);
    LinearLayout list = host.vertical();
    scroll.addView(list, host.matchWrap());
    shell.addView(
        scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

    Dialog dialog = host.showTallDialog(shell, .82f);
    Runnable refresh = () -> renderHistoryList(list, count, clear, dialog);
    LinearLayout filters = host.horizontal();
    String[] choices = {"全部", "我的收藏", "错题本"};
    for (int k = 0; k < choices.length; k++) {
      int index = k;
      Button filter = host.transparentButton(choices[k], host.RED);
      filters.addView(filter, host.weighted());
      filter.setOnClickListener(
          v -> {
            historyFilter = index;
            refresh.run();
          });
    }
    shell.addView(filters, 1, host.matchWrap());
    close.setOnClickListener(v -> dialog.dismiss());
    clear.setOnClickListener(v -> confirmClearHistory(refresh));
    refresh.run();
  }

  private void renderHistoryList(
      LinearLayout list, TextView count, Button clear, Dialog historyDialog) {
    list.removeAllViews();
    JSONArray history = host.store.history();
    count.setText(history.length() + " 条记录");
    clear.setEnabled(history.length() > 0);
    clear.setAlpha(history.length() > 0 ? 1f : .35f);
    host.historyBadge.setText(
        host.store.boolSetting("save_history", true) ? history.length() + " 条" : "已暂停");
    if (history.length() == 0) {
      LinearLayout empty = host.vertical();
      empty.setGravity(Gravity.CENTER);
      empty.setPadding(host.dp(20), host.dp(72), host.dp(20), host.dp(72));
      ImageView emptyIcon = host.iconImage(android.R.drawable.ic_menu_recent_history, host.LINE);
      empty.addView(emptyIcon, host.centeredParams(42, 42));
      TextView emptyTitle = host.centered("暂无搜索记录", 15, host.MUTED);
      emptyTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      empty.addView(emptyTitle, host.margins(host.matchWrap(), 0, host.dp(14), 0, 0));
      list.addView(empty, host.matchWrap());
      return;
    }

    for (int visibleIndex = 0; visibleIndex < history.length(); visibleIndex++) {
      int sourceIndex = history.length() - 1 - visibleIndex;
      JSONObject item = history.optJSONObject(sourceIndex);
      if (item == null
          || historyFilter == 1 && !item.optBoolean("star")
          || historyFilter == 2 && !item.optBoolean("wrong")) continue;
      LinearLayout card = host.vertical();
      card.setPadding(host.dp(14), host.dp(12), host.dp(10), host.dp(12));
      card.setBackground(host.roundRect(host.BACKGROUND, 8));

      LinearLayout meta = host.horizontal();
      meta.setGravity(Gravity.CENTER_VERTICAL);
      TextView time = host.text(historyTime(item, false), 10, host.MUTED);
      meta.addView(time, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

      for (String tag : new String[] {"star", "wrong"}) {
        boolean active = item.optBoolean(tag);
        TextView flag =
            host.centered(
                tag.equals("star") ? (active ? "已收藏" : "收藏") : (active ? "已标错" : "错题"),
                12,
                active ? host.RED : host.MUTED);
        flag.setOnClickListener(
            v -> {
              host.store.mark(sourceIndex, tag);
              renderHistoryList(list, count, clear, historyDialog);
            });
        meta.addView(flag, new LinearLayout.LayoutParams(host.dp(51), host.dp(40)));
      }
      ImageButton delete = host.iconButton(android.R.drawable.ic_menu_delete, host.MUTED, "删除记录");
      meta.addView(
          delete,
          host.margins(
              new LinearLayout.LayoutParams(host.dp(38), host.dp(38)), host.dp(5), 0, 0, 0));
      card.addView(meta, host.matchWrap());

      TextView question = host.text(item.optString("q", "未知题目"), 13, host.INK);
      question.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      question.setMaxLines(2);
      question.setEllipsize(TextUtils.TruncateAt.END);
      question.setLineSpacing(0, 1.08f);
      card.addView(question, host.margins(host.matchWrap(), 0, host.dp(4), host.dp(4), 0));
      card.setContentDescription(historyTime(item, true) + "，" + question.getText());
      card.setOnClickListener(
          v ->
              showHistoryDetail(
                  item, sourceIndex, () -> renderHistoryList(list, count, clear, historyDialog)));
      delete.setOnClickListener(
          v ->
              confirmDeleteHistory(
                  sourceIndex, () -> renderHistoryList(list, count, clear, historyDialog)));
      list.addView(card, host.margins(host.matchWrap(), 0, 0, 0, host.dp(8)));
    }
    if (historyFilter > 0)
      count.setText((historyFilter == 1 ? "我的收藏" : "错题本") + " · " + list.getChildCount() + " 条");
    if (list.getChildCount() == 0) list.addView(host.centered("还没有标记记录", 14, host.MUTED));
  }

  private void showHistoryDetail(JSONObject item, int sourceIndex, Runnable refreshHistory) {
    LinearLayout shell = host.vertical();
    shell.setPadding(host.dp(18), host.dp(16), host.dp(18), host.dp(14));
    shell.setBackground(host.roundRect(host.SURFACE, 8));

    LinearLayout header = host.horizontal();
    header.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout heading = host.vertical();
    TextView title = host.text("历史答案", 20, host.INK);
    title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    heading.addView(title, host.matchWrap());
    heading.addView(
        host.text(historyTime(item, true), 11, host.MUTED),
        host.margins(host.matchWrap(), 0, host.dp(2), 0, 0));
    header.addView(
        heading, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    Button copyAll = host.transparentButton("复制全部", host.BLUE);
    header.addView(copyAll, new LinearLayout.LayoutParams(host.dp(82), host.dp(44)));
    ImageButton close =
        host.iconButton(android.R.drawable.ic_menu_close_clear_cancel, host.MUTED, "关闭详情");
    header.addView(close, new LinearLayout.LayoutParams(host.dp(44), host.dp(44)));
    shell.addView(header, host.matchWrap());
    shell.addView(
        host.divider(), host.margins(host.dividerParams(), 0, host.dp(10), 0, host.dp(10)));

    ScrollView scroll = new ScrollView(host);
    LinearLayout body = host.vertical();
    TextView questionLabel = host.text("题目", 11, host.MUTED);
    questionLabel.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    body.addView(questionLabel, host.matchWrap());
    TextView question = host.text(item.optString("q", "未知题目"), 14, host.INK);
    question.setTextIsSelectable(true);
    question.setLineSpacing(0, 1.12f);
    question.setPadding(host.dp(12), host.dp(10), host.dp(12), host.dp(10));
    question.setBackground(host.roundRect(host.BACKGROUND, 8));
    body.addView(question, host.margins(host.matchWrap(), 0, host.dp(6), 0, host.dp(16)));

    JSONObject answers = item.optJSONObject("a");
    List<String> ids = historyAnswerIds(answers);
    if (ids.isEmpty()) {
      body.addView(
          host.centered("未保存有效答案", 13, host.MUTED),
          host.margins(host.matchWrap(), 0, host.dp(24), 0, host.dp(24)));
    } else {
      for (String id : ids) {
        String answer = answers.optString(id);
        LinearLayout answerCard = host.vertical();
        answerCard.setPadding(host.dp(12), host.dp(10), host.dp(12), host.dp(12));
        answerCard.setBackground(host.roundRect(host.SURFACE, 8, host.LINE, 1));
        LinearLayout answerHeader = host.horizontal();
        answerHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView provider = host.text(providerName(id), 13, providerColor(id));
        provider.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        answerHeader.addView(
            provider, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button copy = host.transparentButton("复制", host.BLUE);
        answerHeader.addView(copy, new LinearLayout.LayoutParams(host.dp(58), host.dp(38)));
        answerCard.addView(answerHeader, host.matchWrap());
        TextView answerText = host.text(answer, 13, host.INK);
        answerText.setTextIsSelectable(true);
        answerText.setLineSpacing(0, 1.12f);
        answerCard.addView(answerText, host.margins(host.matchWrap(), 0, host.dp(5), 0, 0));
        copy.setOnClickListener(v -> host.copyText(providerName(id) + " 答案", answer));
        body.addView(answerCard, host.margins(host.matchWrap(), 0, 0, 0, host.dp(10)));
      }
    }

    Button deleteRecord = host.transparentButton("删除这条记录", host.RED);
    body.addView(deleteRecord, host.margins(host.matchWrap(), 0, host.dp(6), 0, host.dp(4)));
    scroll.addView(body, host.matchWrap());
    shell.addView(
        scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

    Dialog dialog = host.showTallDialog(shell, .86f);
    close.setOnClickListener(v -> dialog.dismiss());
    copyAll.setOnClickListener(v -> host.copyText("历史答案", formatHistory(item)));
    deleteRecord.setOnClickListener(
        v ->
            new AlertDialog.Builder(host)
                .setTitle("删除记录")
                .setMessage("确定删除这条搜索记录吗？")
                .setNegativeButton("取消", null)
                .setPositiveButton(
                    "删除",
                    (d, w) -> {
                      if (host.store.deleteHistoryAt(sourceIndex)) {
                        dialog.dismiss();
                        refreshHistory.run();
                        host.toast("记录已删除");
                      }
                    })
                .show());
  }

  private void confirmDeleteHistory(int sourceIndex, Runnable onDeleted) {
    new AlertDialog.Builder(host)
        .setTitle("删除记录")
        .setMessage("确定删除这条搜索记录吗？")
        .setNegativeButton("取消", null)
        .setPositiveButton(
            "删除",
            (d, w) -> {
              if (host.store.deleteHistoryAt(sourceIndex)) {
                onDeleted.run();
                host.toast("记录已删除");
              }
            })
        .show();
  }

  private void confirmClearHistory(Runnable onCleared) {
    new AlertDialog.Builder(host)
        .setTitle("确认清空")
        .setMessage("将清空所有记录，包括收藏和错题。确定继续吗？")
        .setNegativeButton("取消", null)
        .setPositiveButton(
            "清空",
            (d, w) -> {
              host.store.clearHistory();
              onCleared.run();
              host.toast("搜索历史已清空");
            })
        .show();
  }

  private List<String> historyAnswerIds(JSONObject answers) {
    List<String> ids = new ArrayList<>();
    if (answers == null) return ids;
    for (String id : new String[] {"deepseek", "qwen", "zhipu", "doubao"}) {
      if (isUsableHistoryAnswer(answers.optString(id))) ids.add(id);
    }
    java.util.Iterator<String> keys = answers.keys();
    while (keys.hasNext()) {
      String id = keys.next();
      if (!ids.contains(id) && isUsableHistoryAnswer(answers.optString(id))) ids.add(id);
    }
    return ids;
  }

  private boolean isUsableHistoryAnswer(String answer) {
    return answer != null && !answer.trim().isEmpty();
  }

  private String historyTime(JSONObject item, boolean full) {
    long timestamp = item.optLong("timestamp", 0L);
    if (timestamp > 0L) {
      return new SimpleDateFormat(full ? "yyyy-MM-dd HH:mm" : "MM-dd HH:mm", Locale.CHINA)
          .format(new Date(timestamp));
    }
    String legacy = item.optString("time", "");
    return legacy.isEmpty() ? "时间未知" : legacy;
  }

  private String providerName(String id) {
    if ("question_bank".equals(id)) return "本地题库";
    return Providers.label(host.store.models(), id);
  }

  private int providerColor(String id) {
    if ("deepseek".equals(id)) return host.BLUE;
    if ("qwen".equals(id)) return host.ORANGE;
    if ("zhipu".equals(id)) return Color.rgb(117, 86, 153);
    if ("doubao".equals(id)) return host.GREEN;
    return host.MUTED;
  }

  private String formatHistory(JSONObject item) {
    if (item == null) return "";
    StringBuilder value =
        new StringBuilder("题目：").append(item.optString("q", "未知题目")).append("\n\n");
    JSONObject answers = item.optJSONObject("a");
    for (String id : historyAnswerIds(answers)) {
      value.append(providerName(id)).append("：\n").append(answers.optString(id)).append("\n\n");
    }
    return value.toString().trim();
  }
}
