package com.xuebutong.app.bank;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import java.util.*;

/** 所有写入统一维护题干索引。相似题从索引取出后仍须核对全部选项。 */
public final class BankStore extends SQLiteOpenHelper {
  static final String[] COL = {
    "type", "stem", "a", "b", "c", "d", "e", "f", "g", "h", "answer", "explanation"
  };
  public static final String[] HEADER = {
    "题型", "题目", "选项A", "选项B", "选项C", "选项D", "选项E", "选项F", "选项G", "选项H", "正确答案", "解析"
  };
  static final String[] SELECT = {
    "_id", "type", "stem", "a", "b", "c", "d", "e", "f", "g", "h", "answer", "explanation"
  };

  public BankStore(Context c) {
    super(c.getApplicationContext(), "question-bank.db", null, 2);
  }

  public void onCreate(SQLiteDatabase db) {
    StringBuilder sql =
        new StringBuilder(
            "CREATE TABLE questions (_id INTEGER PRIMARY KEY, stem_key TEXT NOT NULL");
    for (String col : COL) sql.append(", ").append(col).append(" TEXT NOT NULL");
    db.execSQL(sql + ")");
    createIndex(db);
  }

  private void createIndex(SQLiteDatabase db) {
    db.execSQL("CREATE INDEX questions_stem ON questions(stem_key)");
  }

  @Override
  public void onUpgrade(SQLiteDatabase db, int old, int next) {
    if (old >= 2) return;
    for (String c : new String[] {"e", "f", "g", "h", "stem_key"})
      db.execSQL("ALTER TABLE questions ADD COLUMN " + c + " TEXT NOT NULL DEFAULT ''");
    // SQLiteOpenHelper 负责整个升级事务。逐批读旧表，保留原始字段及冲突记录。
    long after = -1;
    for (; ; ) {
      try (Cursor rows =
          db.rawQuery(
              "SELECT _id,stem FROM questions WHERE _id>? ORDER BY _id LIMIT 256",
              new String[] {"" + after})) {
        if (rows.getCount() == 0) break;
        while (rows.moveToNext()) {
          after = rows.getLong(0);
          db.execSQL(
              "UPDATE questions SET stem_key=? WHERE _id=?",
              new Object[] {QuestionMatcher.stem(rows.getString(1)), after});
        }
      }
    }
    createIndex(db);
  }

  public static boolean enabled(Context c) {
    return c.getSharedPreferences("question_bank", 0).getBoolean("enabled", true);
  }

  public static void setEnabled(Context c, boolean value) {
    c.getSharedPreferences("question_bank", 0).edit().putBoolean("enabled", value).apply();
  }

  static final class Row {
    long id;
    String[] data = new String[12];

    Row(Cursor c) {
      id = c.getLong(0);
      for (int i = 0; i < 12; i++) data[i] = c.getString(i + 1);
    }

    QuestionMatcher.Entry entry() {
      return new QuestionMatcher.Entry(
          data[0], data[1], Arrays.copyOfRange(data, 2, 10), data[10], data[11]);
    }
  }

  public static String validate(String[] v) {
    if (v.length != 12) return "应有 12 列";
    for (int i = 0; i < 12; i++) {
      v[i] = v[i].trim();
      if (v[i].length() > 4000) return HEADER[i] + "超过 4000 字";
    }
    if (v[1].isEmpty() || v[10].isEmpty()) return "题目和答案不能为空";
    if (!Arrays.asList("单选题", "多选题", "判断题", "简答题", "填空题").contains(v[0])) return "题型不支持";
    if (v[0].endsWith("选题")) {
      Set<String> seen = new HashSet<>();
      boolean gap = false;
      for (int i = 2; i < 10; i++) {
        if (v[i].isEmpty()) {
          gap = true;
          continue;
        }
        if (gap) return "选项应从 A 起连续填写";
        if (!seen.add(QuestionMatcher.norm(v[i]))) return "选项内容重复";
      }
      if (seen.size() < 2) return "至少填写两个选项";
      String answer = v[10].toUpperCase(Locale.ROOT).replaceAll("[\\s、,，;；]", "");
      if (!answer.matches("[A-H]+")) return "选择题答案请填 A–H";
      Set<Character> letters = new HashSet<>();
      for (char c : answer.toCharArray())
        if (!letters.add(c) || v[2 + c - 'A'].isEmpty()) return "答案重复或选项为空";
      if (v[0].equals("单选题") && answer.length() != 1) return "单选只能有一个答案";
      v[10] = answer;
    }
    return "";
  }

  public QuestionMatcher.Match match(String q) {
    List<QuestionMatcher.Entry> candidates = new ArrayList<>();
    try (Cursor c = byStem(QuestionMatcher.indexKey(q))) {
      while (c.moveToNext()) candidates.add(new Row(c).entry());
    }
    return QuestionMatcher.find(candidates, q);
  }

  private Cursor byStem(String s) {
    return getReadableDatabase()
        .query("questions", SELECT, "stem_key=?", new String[] {s}, null, null, null);
  }

  public int count(String q) {
    return (int)
        android.database.DatabaseUtils.longForQuery(
            getReadableDatabase(),
            "SELECT COUNT(*) FROM questions WHERE instr(stem,?)>0",
            new String[] {q});
  }

  List<Row> list(String q, int offset, int n) {
    List<Row> out = new ArrayList<>();
    try (Cursor c =
        getReadableDatabase()
            .query(
                "questions",
                SELECT,
                "instr(stem,?)>0",
                new String[] {q},
                null,
                null,
                "_id DESC",
                offset + "," + n)) {
      while (c.moveToNext()) out.add(new Row(c));
    }
    return out;
  }

  private static String identity(String[] v) {
    List<String> opts = new ArrayList<>();
    for (int i = 2; i < 10; i++) if (!v[i].isEmpty()) opts.add(QuestionMatcher.norm(v[i]));
    Collections.sort(opts);
    StringBuilder b = new StringBuilder(v[0]);
    opts.add(QuestionMatcher.stem(v[1]));
    for (String opt : opts) b.append('|').append(opt.length()).append(':').append(opt);
    return b.toString();
  }

  private static String value(String[] v) {
    if (!v[0].endsWith("选题")) return v[10];
    List<String> names = new ArrayList<>();
    for (char letter : v[10].toUpperCase(Locale.ROOT).replaceAll("[\\s、,，;；]", "").toCharArray()) {
      if (letter < 'A' || letter > 'H') return v[10];
      String opt = QuestionMatcher.norm(v[letter - 'A' + 2]);
      names.add(opt.length() + ":" + opt);
    }
    Collections.sort(names);
    return names.toString();
  }

  // 返回空字符串、重复或答案冲突。导入预览与事务写入使用同一判重规则。
  private String check(long id, String[] v, Map<String, String> batch) {
    String key = identity(v), answer = value(v);
    String old = batch.get(key);
    if (old == null) {
      try (Cursor c = byStem(QuestionMatcher.stem(v[1]))) {
        while (c.moveToNext()) {
          Row row = new Row(c);
          if (row.id != id && key.equals(identity(row.data))) {
            old = value(row.data);
            if (!answer.equals(old)) break;
          }
        }
      }
    }
    if (old != null) return old.equals(answer) ? "已存在" : "同题答案冲突";
    batch.put(key, answer);
    return "";
  }

  private void write(long id, String[] v) {
    ContentValues row = new ContentValues();
    for (int i = 0; i < COL.length; i++) row.put(COL[i], v[i]);
    row.put("stem_key", QuestionMatcher.stem(v[1]));
    if (id > 0) getWritableDatabase().update("questions", row, "_id=?", new String[] {"" + id});
    else getWritableDatabase().insertOrThrow("questions", null, row);
  }

  void save(long id, String[] v) {
    String issue = validate(v);
    if (issue.isEmpty()) issue = check(id, v, new HashMap<>());
    if (!issue.isEmpty()) throw new IllegalArgumentException(issue);
    write(id, v);
  }

  void delete(long id) {
    getWritableDatabase().delete("questions", "_id=?", new String[] {"" + id});
  }

  static final class Plan {
    List<String[]> add = new ArrayList<>();
    int skipped, errors;
    StringBuilder notes = new StringBuilder();
  }

  Plan preview(List<String[]> rows) {
    Plan plan = new Plan();
    Map<String, String> batch = new HashMap<>();
    int line = 1;
    for (String[] v : rows) {
      line++;
      boolean blank = true;
      for (String a : v)
        if (!a.trim().isEmpty()) {
          blank = false;
          break;
        }
      if (blank) continue;
      String issue = validate(v);
      if (issue.isEmpty()) issue = check(0, v, batch);
      if (issue.isEmpty()) plan.add.add(v);
      else if (issue.equals("已存在")) plan.skipped++;
      else if (++plan.errors <= 12)
        plan.notes.append("\n第 ").append(line).append(" 行 · ").append(issue);
    }
    return plan;
  }

  void insertAll(List<String[]> rows) {
    SQLiteDatabase db = getWritableDatabase();
    db.beginTransaction();
    try {
      Plan fresh = preview(rows);
      if (fresh.add.size() != rows.size()) throw new IllegalStateException("题库已变化，请重新预览");
      for (String[] row : fresh.add) write(0, row);
      db.setTransactionSuccessful();
    } finally {
      db.endTransaction();
    }
  }
}
