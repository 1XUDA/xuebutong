package com.xuebutong.app.net;

import static org.junit.Assert.*;

import com.xuebutong.app.bank.QuestionMatcher;
import org.junit.Test;

public final class AutoModelTest {
  @Test
  public void noKeyToUntrustedRedirectOrInvalidBase() {
    for (String s :
        new String[] {
          "http://example.org/v1",
          "https://name@example.org/v1",
          "https://example.org/?a=1",
          "https://example.org/#stuff",
          "",
          "https://example.org:99999"
        }) assertEquals("", ModelDiscoveryClient.modelsUrl(s, "deepseek"));
    assertTrue(ModelDiscoveryClient.errorMessage(302).contains("跳转"));
  }

  @Test
  public void customPathAndPort() {
    assertEquals(
        "https://localhost:9876/tenant/v1/models",
        ModelDiscoveryClient.modelsUrl("https://localhost:9876/tenant/v1/responses/", "other"));
    assertEquals("https://models/chat/completions", ModelDiscoveryClient.chatUrl("https://models"));
    assertEquals(
        "https://example.org/v1/chat/completions",
        ModelDiscoveryClient.chatUrl("https://example.org/v1/models/"));
  }

  @Test
  public void noFalsePositiveFromFailure() {
    assertFalse(VisionProbe.rejected("429 too many requests"));
    assertFalse(VisionProbe.rejected("bad image format"));
    assertFalse(VisionProbe.rejected("invalid API key"));
    assertTrue(VisionProbe.rejected("This model does not support image input."));
    assertTrue(VisionProbe.rejected("该模型不支持图片输入"));
  }

  @Test
  public void probeNeedsTheActualColorSequence() {
    assertTrue(VisionProbe.matches("红、蓝、绿、红、黄。", "红蓝绿红黄"));
    assertFalse(VisionProbe.matches("红蓝绿蓝黄", "红蓝绿红黄"));
    assertFalse(VisionProbe.matches("验证成功", "红蓝绿红黄"));
  }

  @Test
  public void questionIgnoresTimer() {
    assertTrue(QuestionRecognition.containsQuestion("题目\nA.甲\nB.乙", "倒计时 01:18\n题目\nA.甲\nB.乙"));
  }

  @Test
  public void questionMustRejectAnotherQuestionOrOptionChange() {
    String q = "第1题\n下列不正确的是？\nA.甲\nB.乙";
    for (String other :
        new String[] {
          q.replace("第1", "第2"), q.replace("不", ""), q.replace("乙", "丙"), q.replace("B.乙", "")
        }) assertFalse(QuestionRecognition.containsQuestion(q, other));
  }

  @Test
  public void compareByContentNotLabelStyle() {
    String q = "地球围绕什么运行？\nA\n太阳\nB\n月球";
    assertFalse(QuestionMatcher.lostContent(q, "地球围绕什么运行?\nA.太阳\nB）月球"));
    assertTrue(QuestionMatcher.lostContent(q, "地球围绕什么运行？\nA.月球\nB.太阳"));
  }
}
