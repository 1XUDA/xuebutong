package com.xuebutong.app.answer;

import com.xuebutong.app.bank.QuestionMatcher;
import java.util.LinkedHashSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** 只在返回值符合约定时拆分答案和解析，否则完整保留原文。 */
public final class AnswerFormatter {
  public static final String DEFAULT_TEMPLATE = "{模型名称}\n{题目}\n【答案】{答案}\n【解析】{解析}\n来源：{答案来源}";
  public static final String ANALYSIS_INSTRUCTION =
      "请以 JSON 对象返回，字段 answer 为答案字符串，analysis 为解析字符串。若用户要求只给答案，analysis 填空字符串。不要输出 JSON"
          + " 以外的文字。无法确定时如实写在 answer 中。";

  public static final String FORMAT_INSTRUCTION =
      "请用 JSON 对象返回答案。answer 是字符串，选择题只填正确选项字母，单选如 B，多选如 ACD。"
          + "其他题型只填答案正文，不加标题、来源或解释。analysis 留空。无法确定时请如实说明。";

  public static final class Parts {
    public String answer, analysis, source, question;
    public boolean structured;
  }

  public static Parts parse(String value) {
    Parts p = new Parts();
    String raw = value == null ? "" : value.trim();
    p.source = "";
    p.analysis = "";
    p.question = "";
    if (raw.startsWith("【题库答案】")) {
      p.source = "题库答案";
      raw = raw.substring("【题库答案】".length()).trim();
    } else if (raw.startsWith("【参考题库】")) {
      p.source = "参考题库";
      raw = raw.substring("【参考题库】".length()).trim();
    } else if (raw.startsWith("【AI 作答】")) {
      p.source = "AI 作答";
      raw = raw.substring("【AI 作答】".length()).trim();
    }
    String json = raw.replaceFirst("(?is)^```(?:json)?\\s*", "").replaceFirst("\\s*```$", "");
    try {
      org.json.JSONTokener tokener = new org.json.JSONTokener(json);
      Object parsed = tokener.nextValue();
      if (!(parsed instanceof JSONObject) || tokener.nextClean() != 0)
        throw new IllegalArgumentException();
      JSONObject o = (JSONObject) parsed;
      Object a = o.opt("answer"), b = o.opt("analysis");
      String answer = "";
      if (a instanceof String || a instanceof Number || a instanceof Boolean)
        answer = a.toString().trim();
      if (a instanceof JSONArray) {
        JSONArray list = (JSONArray) a;
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < list.length(); i++) {
          Object item = list.opt(i);
          if (!(item instanceof String || item instanceof Number)) continue;
          if (joined.length() > 0) joined.append("、");
          joined.append(item.toString().trim());
        }
        answer = joined.toString();
      }
      if (!answer.isEmpty()) {
        p.answer = answer;
        p.analysis = b instanceof String ? ((String) b).trim() : "";
        Object q = o.opt("question");
        if (q instanceof String) p.question = ((String) q).trim();
        p.structured = true;
        return p;
      }
    } catch (Exception ignored) {
    }
    p.answer = raw;
    return p;
  }

  private static final Pattern PREFIX =
      Pattern.compile(
          "(?i)^\\s*(?:【|\\[|\\*\\*)?\\s*(?:正确答案|正确选项|参考答案|最终答案|答案|选项|answer)(?-i)(?=[\\s:：】\\]*为是]|[A-HＡ-Ｈ](?![a-z]))"
              + "\\s*(?:】|\\]|\\*\\*)?\\s*(?:为|是)?\\s*[:：]?\\s*(?:\\*\\*)?");
  private static final Pattern DETAIL =
      Pattern.compile(
          "(?i)(?:\\n+|[。；;，,]|\\s+|(?=【))\\s*(?:\\*\\*)?(?:【(?:答案解析|解析|解释|分析|来源|理由|模型名称)】"
              + "|(?:答案解析|解析|解释|分析|来源|理由|模型名称|analysis|explanation)\\s*[:：])");
  private static final Pattern CHOICE_START =
      Pattern.compile(
          "^[（(【\\[]?([A-Ha-hＡ-Ｈａ-ｈ](?:[\\s,，、;；/和及与]*[A-Ha-hＡ-Ｈａ-ｈ])*)"
              + "(?=$|[\\s.．、,，：:。；;）)】\\]（(]|因为|所以|正确|项|选项)");

  // 显示和复制共用同一份纯答案，历史记录仍保留原始资料。
  public static String display(String question, JSONObject answers) {
    LinkedHashSet<String> lines = new LinkedHashSet<>();
    java.util.Iterator<String> keys = answers.keys();
    while (keys.hasNext()) {
      Parts parts = parse(answers.optString(keys.next()));
      String q = parts.question.isEmpty() ? question : parts.question;
      String answer = plain(q, parts.answer);
      if (!answer.isEmpty()) lines.add(answer);
    }
    return android.text.TextUtils.join("\n", lines);
  }

  static String plain(String question, String value) {
    if (value == null) return "";
    String a = value.replace("\r\n", "\n").trim();
    Matcher heading = PREFIX.matcher(a);
    boolean labelled = heading.find();
    if (labelled) a = a.substring(heading.end()).trim();
    Matcher detail = DETAIL.matcher(a);
    if (detail.find()) a = a.substring(0, detail.start()).trim();
    a = a.replaceFirst("^\\*\\*", "").replaceFirst("\\*\\*$", "").trim();
    String q = question == null ? "" : question;
    boolean choice = QuestionMatcher.hasOptions(q) || q.contains("单选题") || q.contains("多选题");
    boolean screenshot = q.startsWith("截图搜题");
    if (choice || screenshot) {
      a = a.replaceFirst("^(?:故选|应选|选择|选)\\s*[:：]?\\s*(?=[A-Ha-hＡ-Ｈａ-ｈ])", "");
    }
    if (choice) {
      String mapped = QuestionMatcher.optionForText(q, a);
      if (!mapped.isEmpty()) return mapped;
      // 兼容模型以逐项正文返回多选，只在每项都能唯一对应时合并。
      String[] items = a.split("[、,，;；\\n]+");
      if (items.length > 1 && items.length <= 8) {
        StringBuilder letters = new StringBuilder();
        for (String item : items) {
          String option = item.trim();
          String text = option.replaceFirst("^[A-HＡ-Ｈ]\\s*[.．:：)）]\\s*", "");
          String key = QuestionMatcher.optionForText(q, text);
          if (key.isEmpty()
              || (!text.equals(option) && !key.equals(selection(option.substring(0, 1))))) {
            letters.setLength(0);
            break;
          }
          letters.append(key);
        }
        if (letters.length() > 0) return selection(letters.toString());
      }
    }
    Matcher start = CHOICE_START.matcher(a);
    if (start.find()) {
      String raw = start.group(1);
      String tail = a.substring(start.end()).trim();
      // 无明确题型时，保留英文单词、公式和句子，避免把 "A + B" 截成 A。
      if (!choice) {
        if (raw.matches(".*[a-hａ-ｈ]{2}.*")) return a;
        if (!tail.isEmpty()
            && (!screenshot && !labelled
                || !tail.matches("(?s)(?:[.．、,，：:。；;）)】\\]（(]|因为|所以|正确|项|选项).*"))) return a;
      }
      String letters = selection(raw);
      if (!letters.isEmpty() && (!choice || QuestionMatcher.validSelection(q, letters)))
        return letters;
    }
    return a;
  }

  private static String selection(String letters) {
    StringBuilder out = new StringBuilder();
    for (char c : letters.toCharArray()) {
      if (c >= 'Ａ' && c <= 'ｈ') c = (char) (c - 0xfee0);
      c = Character.toUpperCase(c);
      if (c >= 'A' && c <= 'H' && out.indexOf(String.valueOf(c)) < 0) out.append(c);
    }
    return out.toString();
  }

  public static String render(
      String template,
      String question,
      String model,
      String raw,
      boolean showQuestion,
      boolean showModel,
      boolean showSource,
      boolean showAnalysis) {
    Parts p = parse(raw);
    if (!showQuestion
        && !showModel
        && !showSource
        && !showAnalysis
        && (DEFAULT_TEMPLATE.equals(template) || "{答案}".equals(template.trim())))
      return plain(p.question.isEmpty() ? question : p.question, p.answer);
    String[] names = {"{题目}", "{模型名称}", "{答案}", "{解析}", "{答案来源}"};
    String[] values = {
      showQuestion ? question : "",
      showModel ? model : "",
      p.answer,
      showAnalysis ? p.analysis : "",
      showSource ? p.source : ""
    };
    StringBuilder out = new StringBuilder();
    for (String line : template.split("\\n", -1)) {
      boolean has = false, nonempty = false;
      java.util.regex.Matcher matcher =
          java.util.regex.Pattern.compile("\\{(?:题目|模型名称|答案|解析|答案来源)\\}").matcher(line);
      StringBuffer rendered = new StringBuffer();
      while (matcher.find()) {
        has = true;
        String replacement = "";
        for (int i = 0; i < names.length; i++)
          if (names[i].equals(matcher.group())) {
            replacement = values[i] == null ? "" : values[i];
            break;
          }
        if (!replacement.isEmpty()) nonempty = true;
        matcher.appendReplacement(rendered, java.util.regex.Matcher.quoteReplacement(replacement));
      }
      matcher.appendTail(rendered);
      if (has && !nonempty) continue;
      if (out.length() > 0) out.append('\n');
      out.append(rendered);
    }
    String result = out.toString().trim();
    // 用户模板意外丢失答案字段时，不能丢掉模型原文。
    if (!template.contains("{答案}")) result = (result.isEmpty() ? "" : result + "\n") + p.answer;
    return result;
  }

  public static String history(String raw) {
    Parts p = parse(raw);
    return (p.source.isEmpty() ? "" : "【" + p.source + "】\n")
        + p.answer
        + (p.structured && !p.analysis.isEmpty() ? "\n解析：" + p.analysis : "");
  }
}
