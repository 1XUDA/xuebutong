package com.xuebutong.app.answer;

import static org.junit.Assert.*;

import org.junit.Test;

public class PlainAnswerTest {
  private static final String Q = "选出正确项\nA. 太阳\nB. 月球\nC. 火星\nD. 木星";

  @Test
  public void singleChoice() {
    assertEquals("A", AnswerFormatter.plain(Q, "答案：A. 太阳\n解析：太阳是恒星"));
    assertEquals("B", AnswerFormatter.plain(Q, "【答案】B（月球）"));
  }

  @Test
  public void multiChoice() {
    assertEquals("AC", AnswerFormatter.plain(Q, "正确选项为 A、C"));
    assertEquals("ABD", AnswerFormatter.plain(Q, "A，B 和 D。"));
    assertEquals("BD", AnswerFormatter.plain(Q, "**答案：** b / d\n解释：原因"));
  }

  @Test
  public void mapFullOptionText() {
    assertEquals("C", AnswerFormatter.plain(Q, "火星"));
    assertEquals("太阳", AnswerFormatter.plain(Q.replace("火星", "太阳"), "太阳"));
  }

  @Test
  public void preserveTextAnswers() {
    assertEquals("1 mW", AnswerFormatter.plain("功率是多少？", "1 mW"));
    assertEquals("HTTP 200 表示成功", AnswerFormatter.plain("解释协议", "HTTP 200 表示成功"));
    assertEquals("第一点\n第二点", AnswerFormatter.plain("简答题", "第一点\n第二点\n解析：第三点"));
    assertEquals("无法确定", AnswerFormatter.plain(Q, "无法确定"));
  }

  @Test
  public void normalizeWidth() {
    assertEquals("AC", AnswerFormatter.plain(Q, "Ａ、Ｃ"));
  }

  @Test
  public void screenshotChoice() {
    assertEquals("D", AnswerFormatter.plain("截图搜题 · 12:35", "D. 木星"));
  }

  @Test
  public void preserveAnswersWithDigitsAndFormulas() {
    assertEquals("CO₂", AnswerFormatter.plain("填空题", "答案：CO₂"));
    assertEquals("5.25", AnswerFormatter.plain("计算题", "5.25"));
    assertEquals("A + B", AnswerFormatter.plain("简答题", "A + B"));
  }

  @Test
  public void multiChoiceWithFullLabels() {
    assertEquals("AC", AnswerFormatter.plain(Q, "A. 太阳、C. 火星"));
    assertEquals("AC", AnswerFormatter.plain(Q, "太阳、火星"));
    assertEquals("AC", AnswerFormatter.plain(Q, "【答案】A、C\n【解析】略"));
    assertEquals("B", AnswerFormatter.plain(Q, "故选B项。"));
  }

  @Test
  public void avoidTruncatingNonChoices() {
    assertEquals("A + B", AnswerFormatter.plain("简答题", "答案：A + B"));
    assertEquals("A + B", AnswerFormatter.plain("截图搜题", "A + B"));
    assertEquals("A human", AnswerFormatter.plain("截图搜题", "A human"));
    assertEquals("face", AnswerFormatter.plain("填空题", "答案：face"));
    assertEquals("answering", AnswerFormatter.plain("填空题", "answering"));
    assertEquals("答案不确定", AnswerFormatter.plain(Q, "答案不确定"));
  }
}
