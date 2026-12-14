package com.xuebutong.app.net;

import static org.junit.Assert.*;

import org.junit.Test;

public class AccessibilityRecheckTest {
  private static final String QUESTION = "地球围绕什么运行？\nA. 太阳\nB. 月球\nC. 火星\nD. 木星";
  private static final String PAGE =
      "返回\n第 1 章 课堂练习\n学习进度更新 19\n单选题（2.0分）\n地球围绕什么运行？\nA\n太阳\nB\n月球\nC\n火星\nD\n木星\n下一题";

  @Test
  public void updatingProgressAndButtonsOutsideQuestionDoNotBlock() {
    assertTrue(QuestionRecognition.containsQuestion(QUESTION, PAGE));
    assertTrue(
        QuestionRecognition.containsQuestion(
            QUESTION, PAGE.replace("更新 19", "更新 20").replace("下一题", "已自动保存 14:10:35")));
  }

  @Test
  public void standaloneLettersAndFullWidthPunctuation() {
    String page = "标题\n地球围绕什么运行?\nＡ、太阳\nＢ：月球\nＣ）火星\nＤ．木星";
    assertTrue(QuestionRecognition.containsQuestion(QUESTION, page));
    assertTrue(QuestionRecognition.containsQuestion("地球围绕什么运行？\nA\n太阳\nB\n月球\nC\n火星\nD\n木星", page));
  }

  @Test
  public void questionFragmentsCanSkipInterfaceText() {
    assertTrue(
        QuestionRecognition.containsQuestion(
            "阅读材料\n哪项正确？\nA. 甲\nB. 乙", "返回\n阅读材料\n收起材料\n哪项正确？\n点击选择\nA. 甲\n选项未选中\nB. 乙\n下一题"));
  }

  @Test
  public void cannotReuseMissingOrReorderedOptions() {
    assertFalse(QuestionRecognition.containsQuestion(QUESTION, PAGE.replace("木星", "海王星")));
    assertFalse(
        QuestionRecognition.containsQuestion(
            QUESTION, PAGE.replace("A\n太阳\nB\n月球", "B\n月球\nA\n太阳")));
    assertFalse(QuestionRecognition.containsQuestion(QUESTION, PAGE.replace("D\n木星", "")));
  }

  @Test
  public void cannotReuseAnswerAfterTurn() {
    assertFalse(QuestionRecognition.containsQuestion(QUESTION, PAGE.replace("地球围绕", "月球围绕")));
    assertFalse(QuestionRecognition.containsQuestion(QUESTION, PAGE.replace("围绕", "不围绕")));
  }

  @Test
  public void keepNumbersOperatorsAndUnits() {
    assertFalse(QuestionRecognition.containsQuestion("1 mW 等于多少瓦？", "1 MW 等于多少瓦？"));
    assertFalse(QuestionRecognition.containsQuestion("计算 10² + 1", "计算 102 + 1"));
    assertFalse(QuestionRecognition.containsQuestion("算式 7-1", "算式 7+1"));
    assertTrue(QuestionRecognition.containsQuestion("算式 ７＋１", "返回\n算式 7 + 1\n下一题"));
  }

  @Test
  public void noQuestionCannotPass() {
    assertFalse(QuestionRecognition.containsQuestion("\u200b   \n", PAGE));
    assertFalse(QuestionRecognition.containsQuestion(QUESTION, null));
    assertFalse(QuestionRecognition.containsQuestion(QUESTION, ""));
  }
}
