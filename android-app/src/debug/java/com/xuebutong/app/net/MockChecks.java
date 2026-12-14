package com.xuebutong.app.net;

import android.content.Context;
import android.util.Log;
import com.xuebutong.app.answer.AnswerFormatter;
import com.xuebutong.app.answer.AnswerOptions;
import com.xuebutong.app.data.AppStore;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;

public final class MockChecks {
  static void check(boolean ok, String label) {
    if (!ok) throw new AssertionError(label);
    Log.i("V7QA", "PASS " + label);
  }

  static AtomicInteger calls = new AtomicInteger();
  static final String PAGE = "地球围绕什么运行？\nA. 月球\nB. 太阳";

  static class Fake extends ModelClient {
    @Override
    public Result ask(JSONObject model, String question, String prompt) {
      calls.incrementAndGet();
      String id = model.optString("id");
      if (id.equals("blocked")) return new Result(false, "限流", 429);
      if (prompt.contains("\"stem\""))
        return new Result(
            true,
            "{\"status\":\"ok\",\"kind\":\"choice\",\"stem\":[\"地球围绕什么运行？\"],\"options\":[\"A."
                + " 月球\",\"B. 太阳\"]}",
            200);
      return new Result(true, "HTTP 200 表示成功", 200);
    }
  }

  private static void checkCatalogAndOrganizer() throws Exception {
    ModelDiscoveryClient.Result catalog =
        ModelDiscoveryClient.parse(
            "demo",
            "{\"data\":{\"models\":[{\"id\":\"one\",\"architecture\":{\"input_modalities\":[\"text\",\"image\"]}},"
                + "{\"id\":\"two\",\"capabilities\":{\"vision\":false}},\"vision-name-only\",\"one\",\"test-embedding\","
                + "{\"model_id\":\"three\",\"input_modalities\":[\"text\"]}]}}",
            "test-local");
    check(catalog.models.size() == 4, "catalog de-dup and filter");
    check(
        catalog.capabilities.get("one") == ModelDiscoveryClient.Vision.YES, "declared image input");
    check(catalog.capabilities.get("two") == ModelDiscoveryClient.Vision.NO, "negative capability");
    check(
        catalog.capabilities.get("three") == ModelDiscoveryClient.Vision.NO, "explicit text only");
    check(
        catalog.capabilities.get("vision-name-only") == ModelDiscoveryClient.Vision.UNKNOWN,
        "no guessing from name");
    String raw = "返回\n期末复习\n单选题（2.0分）\n地球围绕什么运行？\nA\n太阳\nB\n月球\n下一题";
    String organized =
        QuestionRecognition.parse(
            "{\"status\":\"ok\",\"kind\":\"choice\",\"stem\":[\"地球围绕什么运行？\"],\"options\":[\"太阳\",\"月球\"]}",
            raw);
    check("地球围绕什么运行？\nA. 太阳\nB. 月球".equals(organized), "full page to formatted choice");
    String choices =
        "{\"status\":\"ok\",\"kind\":\"choice\",\"stem\":[\"地球围绕什么运行？\"],\"options\":[\"太阳\",\"月球\"]}";
    String noLetters = "习题课\n地球围绕什么运行？\n太阳\n月球\n下一题";
    String bare = QuestionRecognition.parse(choices, noLetters);
    check(QuestionRecognition.containsQuestion(bare, noLetters), "original options without labels");
    String footer = "地球围绕什么运行？\nA.太阳\nB.月球\n自动保存 16:27";
    String picked = QuestionRecognition.parse(choices, footer);
    check(
        !picked.contains("自动保存")
            && QuestionRecognition.containsQuestion(picked, footer.replace("16:27", "16:28")),
        "changing footer");
    String oldFormat =
        "{\"status\":\"ok\",\"kind\":\"choice\",\"stem\":[\"地球围绕什么运行？\"],\"options\":[\"A\",\"太阳\",\"B\",\"月球\"]}";
    check(
        QuestionRecognition.containsQuestion(QuestionRecognition.parse(oldFormat, raw), raw),
        "standalone option labels");
    String exact = "下列说法不正确的是？\nA.甲\nB.乙\nC.丙";
    String omitted =
        QuestionRecognition.parse(
            "{\"status\":\"ok\",\"kind\":\"choice\",\"stem\":[\"下列说法正确的是？\"],\"options\":[\"A.甲\",\"B.乙\"]}",
            exact);
    check(exact.equals(omitted), "recover omitted negative and option");
  }

  public static void run(Context ctx) throws Exception {
    if (!ctx.getPackageName().equals("com.xuebutong.app.dev7")) throw new AssertionError();
    checkCatalogAndOrganizer();
    JSONObject mixed =
        new JSONObject()
            .put("bank", "【题库答案】\n{\"answer\":\"AC\",\"analysis\":\"应当隐藏\"}")
            .put("ai", "【AI 作答】\n{\"answer\":[\"A\",\"C\"]}")
            .put("other", "【AI 作答】\n答案：B. 月球\n解析：不显示");
    String plain =
        com.xuebutong.app.answer.AnswerFormatter.display("单选题\n选出正确项\nA.太阳\nB.月球\nC.火星", mixed);
    check("AC\nB".equals(plain), "only unique plain answers");
    check(
        "42".equals(com.xuebutong.app.answer.AnswerFormatter.parse("{\"answer\":42}").answer),
        "numeric answer");
    check(
        com.xuebutong.app.answer.AnswerFormatter.history(mixed.getString("bank")).contains("应当隐藏"),
        "history retains analysis");
    String classic =
        AnswerFormatter.render(
            AnswerFormatter.DEFAULT_TEMPLATE,
            "题面",
            "本地题库",
            mixed.getString("bank"),
            false,
            true,
            true,
            true);
    check("本地题库\n【答案】AC\n【解析】应当隐藏\n来源：题库答案".equals(classic), "classic window sections");
    check(
        "AC"
            .equals(
                AnswerFormatter.render(
                    "{答案}\n{解析}\n{题目}",
                    "题面",
                    "来源",
                    mixed.getString("bank"),
                    false,
                    false,
                    false,
                    false)),
        "classic template filters");
    check(
        AnswerFormatter.render(
                "{题目}", "价格 $10", "模型", mixed.getString("bank"), true, true, true, true)
            .equals("价格 $10\nAC"),
        "classic fallback preserves answer");
    android.content.SharedPreferences profile = ctx.getSharedPreferences("qa_answer_profiles", 0);
    profile.edit().clear().putString("template", "旧版{答案}").putBoolean("analysis", true).apply();
    AnswerOptions defaults = new AnswerOptions(profile);
    check(
        !defaults.toolbar
            && !defaults.analysis
            && "AC".equals(defaults.render(PAGE, "本地题库", mixed.getString("bank"))),
        "upgrade defaults to answers only");
    profile.edit().putBoolean("showAnalysis", true).apply();
    AnswerOptions changed = new AnswerOptions(profile);
    check(
        changed.analysis
            && !changed.toolbar
            && changed.render(PAGE, "本地题库", mixed.getString("bank")).contains("应当隐藏"),
        "independent display fields");
    profile.edit().clear().apply();
    AppStore store = new AppStore(ctx);
    JSONArray prior = store.models();
    String before = store.stringSetting("route", "single");
    JSONArray entries = new JSONArray();
    for (String id : new String[] {"blocked", "a", "b"})
      entries.put(
          new JSONObject()
              .put("id", id)
              .put("enabled", true)
              .put("directConfig", true)
              .put("apiKey", "demo")
              .put("model", "demo")
              .put("apiUrl", "https://example.invalid/v1/chat/completions"));
    try {
      check(store.saveModels(entries), "temporary mock configuration");
      for (String route : new String[] {"local", "single", "fallback", "parallel"}) {
        calls.set(0);
        store.set("route", route);
        QueryEngine e = new QueryEngine(ctx, store, "作答", Fake::new);
        try {
          if (route.equals("local") || route.equals("single")) {
            boolean stopped = false;
            try {
              e.recognize(PAGE);
            } catch (IllegalStateException err) {
              stopped = true;
            }
            check(
                stopped && calls.get() == (route.equals("local") ? 0 : 1), route + " target count");
            continue;
          }
          check(e.recognize(PAGE).equals(PAGE) && calls.get() == 2, route + " recognition");
          JSONObject results = e.answer(PAGE);
          check(
              results.getString("a").contains("HTTP 200")
                  && results.length() == (route.equals("fallback") ? 1 : 2),
              route + " HTTP answer");
          e.cancel();
          boolean stopped = false;
          try {
            e.newClient();
          } catch (IllegalStateException ok) {
            stopped = true;
          }
          check(stopped, "cancel");
        } finally {
          e.cancel();
        }
      }
    } finally {
      store.saveModels(prior);
      store.set("route", before);
    }
    Log.i("V7QA", "MOCK_PASS");
  }
}
