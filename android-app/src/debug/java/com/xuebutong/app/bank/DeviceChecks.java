package com.xuebutong.app.bank;

import android.content.*;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;
import com.xuebutong.app.data.AppStore;
import com.xuebutong.app.net.*;
import java.io.*;
import java.util.*;
import org.json.*;

public final class DeviceChecks {
  static void check(boolean ok, String what) {
    if (!ok) throw new AssertionError(what);
    Log.i("V7QA", "PASS " + what);
  }

  public static void run(Context ctx) throws Exception {
    if (!ctx.getPackageName().equals("com.xuebutong.app.dev7")) throw new AssertionError();
    if (ctx.getDatabasePath("question-bank.db").exists())
      throw new IllegalStateException("new test installation required");
    try (SQLiteDatabase db = ctx.openOrCreateDatabase("question-bank.db", 0, null)) {
      db.execSQL(
          "CREATE TABLE questions (_id INTEGER PRIMARY KEY, type TEXT NOT NULL, stem TEXT NOT NULL,"
              + " a TEXT NOT NULL, b TEXT NOT NULL, c TEXT NOT NULL, d TEXT NOT NULL, answer TEXT"
              + " NOT NULL, explanation TEXT NOT NULL)");
      db.execSQL(
          "INSERT INTO questions VALUES (1,'单选题','地球围绕什么运行？','月球','太阳','火星','木星','B','地球绕太阳公转。')");
      db.setVersion(1);
    }
    SharedPreferences p = ctx.getSharedPreferences("xuebutong_v5", 0);
    String secret = UUID.randomUUID().toString();
    JSONArray demo =
        new JSONArray()
            .put(new JSONObject().put("id", "demo").put("apiKey", secret).put("enabled", false));
    p.edit().putString("models", demo.toString()).commit();
    AppStore store = new AppStore(ctx);
    check(
        new AppStore(ctx).models().getJSONObject(0).getString("apiKey").equals(secret)
            && !p.contains("models")
            && !p.getString("sealed_models", "").contains(secret),
        "encrypted migration");
    String prefix = new String(new char[220]).replace('\0', '题');
    store.addHistory(prefix + "甲", new JSONObject());
    store.addHistory(prefix + "乙", new JSONObject());
    check(store.history().length() == 2, "long histories");
    store.mark(0, "star");
    store.mark(1, "wrong");
    check(
        store.history().getJSONObject(0).getBoolean("star")
            && store.history().getJSONObject(1).getBoolean("wrong"),
        "marks");
    store.set("route", "local");
    String q = "地球围绕什么运行？\nA. 太阳\nB. 月球\nC. 火星\nD. 木星";
    QueryEngine engine = new QueryEngine(ctx, store, "");
    check(engine.lookup(q).answer.equals("A"), "offline v1 -> v2 option mapping");
    check(engine.vision() == null, "no vision in local mode");
    engine.cancel();
    try (BankStore db = new BankStore(ctx)) {
      String[] v = {
        "单选题", "与 3 + 5 相等的是？", "1", "2", "3", "4", "5", "6", "7", "8", "H", "示例 < > &"
      };
      db.save(0, v);
      check(
          db.match("与 3 + 5 相等的是？\nA.1\nB.2\nC.3\nD.4\nE.5\nF.6\nG.7\nH.8").answer.equals("H"),
          "eight options");
      String[] other = v.clone();
      other[10] = "A";
      BankStore.Plan plan = db.preview(Arrays.asList(v, other));
      check(plan.skipped == 1 && plan.errors == 1, "duplicate/conflict");
      ByteArrayOutputStream os = new ByteArrayOutputStream();
      BankWorkbook.write(os, db);
      List<String[]> rows = BankWorkbook.read(new ByteArrayInputStream(os.toByteArray()));
      check(
          rows.size() == 2 && rows.get(0)[11].equals(v[11]) && rows.get(0)[10].equals("H"),
          "xlsx round trip");
      try (InputStream legacy = ctx.getAssets().open("bank/template.xlsx")) {
        BankWorkbook.read(legacy);
      }
      check(true, "v1 template");
      ArrayList<String[]> items = new ArrayList<>();
      for (int i = 0; i < 9998; i++)
        items.add(
            new String[] {
              "简答题", "计算整数 " + i + " 加一", "", "", "", "", "", "", "", "", "" + (i + 1), ""
            });
      long begin = System.currentTimeMillis();
      db.insertAll(items);
      long elapsed = System.currentTimeMillis() - begin;
      check(db.count("") == 10000 && db.list("", 0, 40).size() == 40, "10k bank " + elapsed + "ms");
      begin = System.currentTimeMillis();
      for (int i = 0; i < 100; i++)
        if (!db.match("计算整数 " + i + " 加一").answer.equals("" + (i + 1)))
          throw new AssertionError("index");
      check(true, "100 queries " + (System.currentTimeMillis() - begin) + "ms");
    }
    Log.i("V7QA", "ALL_PASS");
  }
}
