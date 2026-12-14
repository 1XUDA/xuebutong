package com.xuebutong.app.answer;

import android.content.SharedPreferences;
import com.xuebutong.app.data.AppStore;

/** 只有一套配置。新键确保从有旧模板的版本升级时，也先只显示答案。 */
public final class AnswerOptions {
  public final boolean question, model, source, analysis, toolbar, copy, onlyAnswer, columns;
  public final String template;

  public AnswerOptions(SharedPreferences p) {
    question = p.getBoolean("showQuestion", false);
    model = p.getBoolean("showModel", false);
    source = p.getBoolean("showSource", false);
    analysis = p.getBoolean("showAnalysis", false);
    toolbar = p.getBoolean("showToolbar", false);
    copy = p.getBoolean(AnswerSettingsActivity.COPY_ON_TAP, false);
    onlyAnswer = p.getBoolean("copyOnlyAnswer", true);
    columns = p.getBoolean("showColumns", false);
    template = p.getString("answerTemplate", AnswerFormatter.DEFAULT_TEMPLATE);
  }

  public String prompt(String prompt) {
    if (!analysis) return prompt + "\n\n" + AnswerFormatter.FORMAT_INSTRUCTION;
    if (AppStore.DEFAULT_PROMPT.equals(prompt)) prompt = "请准确回答题目，并提供简短解析。";
    return prompt + "\n\n" + AnswerFormatter.ANALYSIS_INSTRUCTION;
  }

  public String render(String title, String provider, String raw) {
    return AnswerFormatter.render(
        template, title, provider, raw, question, model, source, analysis);
  }
}
