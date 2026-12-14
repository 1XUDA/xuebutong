package com.xuebutong.app.bank;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 只接受题干和完整选项一致的唯一结果；不进行模糊猜测。 */
public final class QuestionMatcher {
  private static final Pattern OPTION =
      Pattern.compile("^[ \\t]*([A-HＡ-Ｈ])(?:[ \\t]*[.．、:：)）][ \\t]*(.*)|[ \\t]+(.+)|[ \\t]*)$");

  public static final class Entry {
    public final String type, stem, answer, explanation;
    public final String[] options;

    public Entry(String type, String stem, String[] options, String answer, String explanation) {
      this.type = type;
      this.stem = stem;
      this.options = options;
      this.answer = answer;
      this.explanation = explanation;
    }
  }

  public static final class Match {
    public final String answer, explanation;

    Match(String answer, String explanation) {
      this.answer = answer;
      this.explanation = explanation;
    }
  }

  // 只折叠全角 ASCII，不改变单位大小写、上下标和数字之间的分隔。
  public static String norm(String text) {
    String s = width(text == null ? "" : text);
    return s.replaceAll("[\\u200b\\ufeff]", "")
        .trim()
        .replaceAll("(?<=[a-zA-Z0-9])[\\s\\p{Z}]+(?=[a-zA-Z0-9])", String.valueOf((char) 1))
        .replaceAll("[\\s\\p{Z}]+", "")
        .replace((char) 1, ' ');
  }

  private static String width(String s) {
    StringBuilder b = new StringBuilder();
    for (char c : s.toCharArray()) b.append(c >= 0xff01 && c <= 0xff5e ? (char) (c - 0xfee0) : c);
    return b.toString();
  }

  public static String indexKey(String question) {
    return parse(question).stem;
  }

  public static int optionCount(String question) {
    return parse(question).options.size();
  }

  /** 只将完整且唯一命中的选项内容转换为当前题面上的选项字母。 */
  public static String optionForText(String question,String answer) {
    Parsed p=parse(question);
    String value=norm(answer), found="";
    if (!p.valid || p.options.size()<2 || value.isEmpty() || value.matches("[A-HＡ-Ｈ]+")) return "";
    for (Map.Entry<String,String> option:p.options.entrySet()) {
      if (!option.getValue().equals(value)) continue;
      if (!found.isEmpty()) return "";
      found=option.getKey();
    }
    return found;
  }

  public static boolean validSelection(String question,String letters) {
    Parsed p=parse(question);
    if (p.options.isEmpty()) return true;
    for(char c:letters.toCharArray()) if(!p.options.containsKey(String.valueOf(c))) return false;
    return true;
  }

  public static boolean hasOptions(String q) {
    return optionCount(q) >= 2;
  }

  public static boolean complete(String question) {
    Parsed p = parse(question);
    if (!p.valid || p.stem.length() < 2) return false;
    if (p.options.isEmpty()) return p.type == null || !p.type.endsWith("选题");
    if (p.options.size() < 2 || p.options.containsValue("")) return false;
    int i = 0;
    for (String k : p.options.keySet()) if (k.charAt(0) != 'A' + i++) return false;
    return true;
  }

  public static String stem(String text) {
    String s = width(text).trim();
    s = s.replaceFirst("^(?:\\[|\\()?(?:单选题|多选题|判断题|填空题|简答题)(?:\\]|\\))?[：:]?[ \\t]*\\n", "");
    s = s.replaceFirst("^(?:(?:第[0-9一二三四五六七八九十]+题)|(?:[0-9]{1,4}[.、)）](?![0-9])))[ \\t]*", "");
    s =
        s.replaceFirst(
            "(?:\\n[ \\t]*(?:单选题|多选题|判断题|填空题|简答题|单选|多选|判断|简答)|[ \\t]+(?:单选题|多选题|判断题|填空题|简答题|单选|多选|判断|简答))$",
            "");
    s = s.replaceFirst("(?<=[。！？.!?])(?:单选题|多选题|判断题|填空题|简答题|单选|多选|判断|简答)$", "");
    return norm(s);
  }

  private static final class Parsed {
    String stem, type;
    LinkedHashMap<String, String> options = new LinkedHashMap<>();
    boolean valid = true;
  }

  private static Parsed parse(String question) {
    Parsed p = new Parsed();
    StringBuilder head = new StringBuilder();
    String key = null;
    StringBuilder part = new StringBuilder();
    for (String line : question.split("\\r?\\n")) {
      Matcher m = OPTION.matcher(line);
      if (m.matches()) {
        if (key != null) {
          p.options.put(key, norm(part.toString()));
          part.setLength(0);
        }
        key = width(m.group(1));
        if (p.options.containsKey(key)) {
          p.valid = false;
          return p;
        }
        String initial = m.group(2) != null ? m.group(2) : m.group(3);
        if (initial != null) part.append(initial);
      } else if (key == null) {
        if (head.length() > 0) head.append('\n');
        head.append(line);
      } else {
        if (part.length() > 0) part.append('\n');
        part.append(line);
      }
    }
    if (key != null) p.options.put(key, norm(part.toString()));
    String heading = width(head.toString()).trim();
    Matcher type =
        Pattern.compile(
                "^(?:\\[|\\()?(单选题|多选题|判断题|填空题|简答题)(?:\\]|\\))?[：:]?[ \\t]*\\n|(?:\\s+|(?<=[。！？.!?]))(单选题|多选题|判断题|填空题|简答题|单选|多选|判断|简答)$")
            .matcher(heading);
    if (type.find()) {
      String t = type.group(1) != null ? type.group(1) : type.group(2);
      p.type = t.endsWith("题") ? t : t + "题";
    }
    p.stem = stem(heading);
    return p;
  }

  /** 仅在单题结构明确时用于恢复漏字、漏选项或选项错位的原题。 */
  public static boolean lostContent(String original, String organized) {
    Parsed source = parse(original), result = parse(organized);
    if (!source.valid || source.options.isEmpty()) return false;
    if (!result.valid || !source.options.equals(result.options)) return true;
    String stem = source.stem.replaceFirst("[？?。]$", "");
    String converted = result.stem.replaceFirst("[？?。]$", "");
    return !stem.equals(converted);
  }

  public static Match find(List<Entry> entries, String question) {
    if (!complete(question)) return null;
    Parsed p = parse(question);
    if (!p.valid || p.stem.length() < 2) return null;
    Entry found = null;
    for (Entry entry : entries) {
      if (!p.stem.equals(stem(entry.stem)) || (p.type != null && !p.type.equals(entry.type)))
        continue;
      boolean choice = entry.type.equals("单选题") || entry.type.equals("多选题");
      if (choice) {
        Set<String> expected = new HashSet<>();
        int count = 0;
        for (String option : entry.options)
          if (!norm(option).isEmpty()) {
            count++;
            expected.add(norm(option));
          }
        if (expected.size() != count
            || count < 2
            || p.options.size() != count
            || !new HashSet<>(p.options.values()).equals(expected)) continue;
      } else if (!p.options.isEmpty()) continue;
      if (found != null) return null;
      found = entry;
    }
    if (found == null) return null;
    String answer = found.answer.trim();
    if (answer.isEmpty()) return null;
    if (found.type.equals("单选题") || found.type.equals("多选题")) {
      String letters = answer.toUpperCase(Locale.ROOT).replaceAll("[\\s、,，;；]", "");
      if (!letters.matches("[A-H]+")) return null;
      StringBuilder mapped = new StringBuilder();
      Set<Character> seen = new HashSet<>();
      for (char ch : letters.toCharArray()) {
        if (!seen.add(ch)) return null;
        if (ch - 'A' >= found.options.length) return null;
        String target = norm(found.options[ch - 'A']);
        if (target.isEmpty()) return null;
        for (Map.Entry<String, String> option : p.options.entrySet())
          if (option.getValue().equals(target)) mapped.append(option.getKey());
      }
      if (mapped.length() != letters.length() || (found.type.equals("单选题") && mapped.length() != 1))
        return null;
      answer = mapped.toString();
    }
    return new Match(answer, found.explanation);
  }
}
