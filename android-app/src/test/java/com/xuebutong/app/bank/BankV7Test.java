package com.xuebutong.app.bank;

import static org.junit.Assert.*;

import com.xuebutong.app.net.QuestionRecognition;
import java.util.*;
import org.junit.Test;

public class BankV7Test {
  private static String[] row() {
    return new String[] {"单选题", "哪个等于八？", "1", "2", "3", "4", "5", "6", "7", "8", "H", ""};
  }

  @Test
  public void eightOptions() {
    assertEquals("", BankStore.validate(row()));
  }

  @Test
  public void noGaps() {
    String[] data = row();
    data[6] = "";
    assertFalse(BankStore.validate(data).isEmpty());
    assertFalse(QuestionMatcher.complete("哪一项？\nA.1\nC.2"));
  }

  @Test
  public void optionEightMapsToFirst() {
    QuestionMatcher.Entry item =
        new QuestionMatcher.Entry("单选题", "哪个等于八？", Arrays.copyOfRange(row(), 2, 10), "H", "");
    assertEquals(
        "A",
        QuestionMatcher.find(
                Collections.singletonList(item), "哪个等于八？\nA.8\nB.2\nC.3\nD.4\nE.5\nF.6\nG.7\nH.1")
            .answer);
  }

  @Test
  public void preserveCaseAndPowers() {
    assertNotEquals(QuestionMatcher.norm("Pa"), QuestionMatcher.norm("pA"));
    assertNotEquals(QuestionMatcher.norm("CO₂"), QuestionMatcher.norm("CO2"));
    assertNotEquals(QuestionMatcher.norm("1 23"), QuestionMatcher.norm("123"));
  }

  @Test
  public void ignoreLayoutOnly() {
    assertEquals(QuestionMatcher.norm("Ａ。甲"), QuestionMatcher.norm("A。甲"));
    assertFalse(QuestionRecognition.matches("水的化学式是什么？", "水的化学式是什么？\n请给出解释"));
  }

  @Test
  public void keepMathFraction() {
    assertTrue(QuestionRecognition.local("以下哪个是分数？\nA\n1/2\nB\n3").contains("1/2"));
  }

  @Test
  public void schoolNavigation() {
    String raw = "返回\n章节测验\n1. 单选题（2.0分）\n哪个正确？\nA.甲\nB.乙\n下一题";
    assertEquals("单选题\n哪个正确？\nA.甲\nB.乙", QuestionRecognition.local(raw));
  }

  @Test
  public void typeCheck() {
    assertFalse(QuestionMatcher.complete("单选题\n哪个正确？"));
    assertFalse(QuestionMatcher.complete("单选题\n哪个正确？\nA.甲\nB.甲\nB.乙"));
  }
}
