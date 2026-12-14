package com.xuebutong.app.bank;

import static org.junit.Assert.*;

import com.xuebutong.app.net.QuestionRecognition;
import java.util.Collections;
import org.junit.Test;

/** 学不通题意保真回归测试。放在 QuestionMatcherTest.java 同一目录即可运行。 期望行为为遇到不确定的匹配就放弃。后两项使用模拟的识题片段，不请求真实模型。 */
public final class QuestionIntegrityTest {
  private QuestionMatcher.Match lookup(String stem, String answer, String query) {
    QuestionMatcher.Entry item =
        new QuestionMatcher.Entry("简答题", stem, new String[] {"", "", "", ""}, answer, "");
    return QuestionMatcher.find(Collections.singletonList(item), query);
  }

  private void expectMiss(String stem, String answer, String query) {
    QuestionMatcher.Match match = lookup(stem, answer, query);
    if (match != null) {
      fail("题库「" + stem + "」错误命中「" + query + "」，返回 " + match.answer);
    }
  }

  @Test
  public void sameUnitWithExtraSpaceShouldMatch() {
    assertEquals("0.001 瓦", lookup("1 mW 等于多少瓦？", "0.001 瓦", "1 mW等于多少瓦？").answer);
  }

  @Test
  public void exactQuestionWithNavigationShouldMatch() {
    assertTrue(QuestionRecognition.matches("哪项正确？\nA.甲\nB.乙", "第1题\n哪项正确？\nA.甲\nB.乙\n下一题"));
  }

  @Test
  public void unitPrefixesAreCaseSensitive() {
    expectMiss("1 mW 等于多少瓦？", "0.001 瓦", "1 MW 等于多少瓦？");
  }

  @Test
  public void exponentMustNotBecomeDigit() {
    expectMiss("2² + 1 等于多少？", "5", "22 + 1 等于多少？");
  }

  @Test
  public void digitMustNotBecomeExponent() {
    expectMiss("102 是多少？", "102", "10² 是多少？");
  }

  @Test
  public void mustNotSkipNegationBetweenFragments() {
    String page = "下列说法不正确的是？\nA.1+1=2\nB.1+1=3";
    String extracted = "下列说法\n正确的是？\nA.1+1=2\nB.1+1=3";
    assertFalse("片段之间漏掉否定词，复核应拒绝", QuestionRecognition.matches(extracted, page));
  }

  @Test
  public void mustNotLoseFinalOption() {
    String page = "以下哪个是质数？\nA.4\nB.9\nC.5";
    String extracted = "以下哪个是质数？\nA.4\nB.9";
    assertFalse("缺少正确选项 C，复核应拒绝", QuestionRecognition.matches(extracted, page));
  }
}
