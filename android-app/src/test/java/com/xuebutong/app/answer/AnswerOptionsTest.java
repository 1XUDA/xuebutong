package com.xuebutong.app.answer;

import static org.junit.Assert.*;

import android.content.SharedPreferences;
import com.xuebutong.app.data.AppStore;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class AnswerOptionsTest {
  private final Map<String, Object> prefs = new HashMap<>();

  private AnswerOptions read() {
    return new AnswerOptions(
        (SharedPreferences)
            Proxy.newProxyInstance(
                SharedPreferences.class.getClassLoader(),
                new Class<?>[] {SharedPreferences.class},
                (obj, method, args) -> prefs.getOrDefault(args[0], args[1])));
  }

  @Test
  public void upgradeIsConciseEvenWithLegacyTemplate() {
    prefs.put("analysis", true);
    prefs.put("source", true);
    prefs.put("template", "旧模板{答案}");
    AnswerOptions options = read();
    assertFalse(
        options.question
            || options.model
            || options.source
            || options.analysis
            || options.toolbar
            || options.copy);
    assertEquals("AC", options.render("多选题", "模型", "答案：A、C"));
  }

  @Test
  public void checkboxesAreIndependent() {
    prefs.put("showSource", true);
    AnswerOptions options = read();
    assertFalse(options.model || options.toolbar || options.analysis || options.question);
    assertEquals("【答案】B\n来源：题库答案", options.render("题目", "模型", "【题库答案】B"));
    prefs.put("showToolbar", true);
    assertFalse(read().copy);
    prefs.put("copyOnTap", true);
    assertTrue(read().copy && read().onlyAnswer);
  }

  @Test
  public void toolbarDoesNotChangeAnswer() {
    prefs.put("showToolbar", true);
    assertEquals("AC", read().render("多选题", "模型", "A、C"));
    assertFalse(read().analysis);
  }

  @Test
  public void analysisRequiresOptIn() {
    assertTrue(read().prompt(AppStore.DEFAULT_PROMPT).contains(AnswerFormatter.FORMAT_INSTRUCTION));
    prefs.put("showAnalysis", true);
    assertTrue(read().prompt(AppStore.DEFAULT_PROMPT).contains("提供简短解析"));
    assertTrue(read().prompt("用户指令").startsWith("用户指令\n"));
    assertFalse(read().toolbar);
  }

  @Test
  public void templateKeepsAnswerAndFiltersFields() {
    prefs.put("answerTemplate", "{模型名称}\n{题目}\n答：{答案}\n来源：{答案来源}");
    prefs.put("showModel", true);
    assertEquals("模型\n答：C", read().render("问题", "模型", "【AI 作答】C"));
  }
}
