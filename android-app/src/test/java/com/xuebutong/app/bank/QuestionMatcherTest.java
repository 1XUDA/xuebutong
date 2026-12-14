package com.xuebutong.app.bank;

import static org.junit.Assert.*;

import java.util.*;
import org.junit.Test;

public final class QuestionMatcherTest {
  private QuestionMatcher.Entry choice(String type, String answer) {
    return new QuestionMatcher.Entry(
        type, "地球围绕什么运行？", new String[] {"月球", "太阳", "火星", "木星"}, answer, "地球围绕太阳运行。");
  }

  private QuestionMatcher.Match find(String question, QuestionMatcher.Entry... entries) {
    return QuestionMatcher.find(Arrays.asList(entries), question);
  }

  @Test
  public void exactAndReorderedOptionsMapToCurrentLetters() {
    QuestionMatcher.Match match = find("地球围绕什么运行？\nA. 月球\nB. 太阳\nC. 火星\nD. 木星", choice("单选题", "B"));
    assertNotNull(match);
    assertEquals("B", match.answer);
    match = find("第1题 地球围绕什么运行？\nA.太阳\nB.月球\nC.火星\nD.木星", choice("单选题", "B"));
    assertNotNull(match);
    assertEquals("A", match.answer);
    match = find("1. 地球围绕什么运行？单选\nA.月球\nB.太阳\nC.火星\nD.木星", choice("单选题", "B"));
    assertNotNull(match);
    assertEquals("B", match.answer);
  }

  @Test
  public void acceptsSeparatedLabelsAndWrappedOptions() {
    QuestionMatcher.Entry e =
        new QuestionMatcher.Entry(
            "多选题", "哪些是哺乳动物？", new String[] {"蓝鲸", "青蛙", "蝙蝠", "鳄鱼"}, "AC", "解析");
    QuestionMatcher.Match match = find("多选题\n1. 哪些是哺乳动物？\nＡ\n蓝\n鲸\nB\n青蛙\nC、蝙蝠\nD 鳄鱼", e);
    assertNotNull(match);
    assertEquals("AC", match.answer);
  }

  @Test
  public void rejectsChangesIncompleteOptionsAndAmbiguousMatches() {
    assertNull(find("地球不围绕什么运行？\nA.月球\nB.太阳\nC.火星\nD.木星", choice("单选题", "B")));
    assertNull(find("地球围绕什么运行？\nA.月球\nB.太阳\nC.火星", choice("单选题", "B")));
    assertNull(find("地球围绕什么运行？\nA.月球\nB.太阳\nC.火星\nD.木星", choice("单选题", "B"), choice("单选题", "A")));
    assertNull(find("多选题\n地球围绕什么运行？\nA.月球\nB.太阳\nC.火星\nD.木星", choice("单选题", "B")));
  }

  @Test
  public void matchesTextOnlyIfCompleteAndUnique() {
    QuestionMatcher.Entry e =
        new QuestionMatcher.Entry("简答题", "水的化学式是什么？", new String[] {"", "", "", ""}, "H₂O", "");
    assertEquals("H₂O", find("水的化学式是什么？", e).answer);
    assertNull(find("水的化学式是什么？\n还有其他题目", e));
  }

  @Test
  public void rejectsInvalidOrDuplicateAnswers() {
    assertNull(find("地球围绕什么运行？\nA.月球\nB.太阳\nC.火星\nD.木星", choice("单选题", "AB")));
    assertNull(find("地球围绕什么运行？\nA.月球\nB.太阳\nC.火星\nD.木星", choice("多选题", "BB")));
  }

  @Test
  public void doesNotTreatDecimalAsQuestionNumber() {
    QuestionMatcher.Entry e =
        new QuestionMatcher.Entry("简答题", "5米是多少厘米？", new String[] {"", "", "", ""}, "500", "");
    assertNull(find("1.5米是多少厘米？", e));
  }
}
