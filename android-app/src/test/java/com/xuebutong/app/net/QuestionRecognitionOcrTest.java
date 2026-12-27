package com.xuebutong.app.net;

import static org.junit.Assert.*;
import com.xuebutong.app.bank.QuestionMatcher;
import org.junit.Test;

public final class QuestionRecognitionOcrTest {
  // 真机考试页本地 OCR 的实际输出样式（含水印、计时、按钮等杂行）。
  private static final String OCR =
      "15:44\n"
          + "徐达 (202431960129)\n"
          + "反馈\n"
          + "58'57\"\n"
          + "1/25\n"
          + "答题卡\n"
          + "131960\n"
          + "20243190\n"
          + "单选题\n"
          + "（共25题，100.0分）\n"
          + "单题限时①00:58\n"
          + "1．（4.0分）当使用AdaBoost算法进行多分类任务\n"
          + "时，通常采用的方法是(\n"
          + "徐达\n"
          + "43196012\n"
          + "徐60129\n"
          + "A\n"
          + "以上方法都可以\n"
          + "B\n"
          + "—对多(One-vs-Rest)\n"
          + "徐心\n"
          + "p129\n"
          + "C\n"
          + "多对多(Many-vs-Many)\n"
          + "D\n"
          + "直接扩展AdaBoost算法到多分类\n"
          + "本场考试设置了单题限时，只能顺序作答，请确认好答案后提交\n"
          + "上一题\n"
          + "下一题";

  @Test public void keepsStemAndOptionsFromFullScreenOcr() {
    String page = QuestionRecognition.local(OCR);
    assertTrue(page.contains("当使用AdaBoost算法进行多分类任务"));
    assertTrue(page.contains("直接扩展AdaBoost算法到多分类"));
    assertFalse(page.contains("下一题"));
  }

  @Test public void organizedQuestionMatchesOcrPage() {
    String question =
        "1．（4.0分）当使用AdaBoost算法进行多分类任务时，通常采用的方法是(\n"
            + "A. 以上方法都可以\n"
            + "B. —对多(One-vs-Rest)\n"
            + "C. 多对多(Many-vs-Many)\n"
            + "D. 直接扩展AdaBoost算法到多分类";
    assertTrue(QuestionMatcher.complete(question));
    assertEquals(4, QuestionMatcher.optionCount(question));
    assertTrue(QuestionRecognition.containsQuestion(question, OCR));
  }
}
