package com.xuebutong.app.net;

import android.content.Context;
import com.xuebutong.app.bank.*;
import com.xuebutong.app.data.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** 每次点击独立持有一组可取消请求。只按用户选择的策略发送题目。 */
public final class QueryEngine {
  private final Context context;
  private final String policy, prompt;
  private final List<JSONObject> models = new ArrayList<>();
  private final Set<ModelClient> clients = Collections.newSetFromMap(new ConcurrentHashMap<>());
  private volatile boolean cancelled;
  private final boolean bank;
  private final JSONObject imageModel;
  private final ExecutorService pool = Executors.newFixedThreadPool(3);

  private final java.util.function.Supplier<ModelClient> factory;

  public QueryEngine(Context ctx, AppStore store, String prompt) {
    this(ctx, store, prompt, ModelClient::new);
  }

  QueryEngine(
      Context ctx,
      AppStore store,
      String prompt,
      java.util.function.Supplier<ModelClient> factory) {
    this.factory = factory;
    context = ctx;
    this.prompt = prompt;
    policy = store.stringSetting("route", "single");

    JSONArray rows = store.models();
    imageModel = "local".equals(policy) ? null : Providers.vision(rows);
    String primary = store.stringSetting("primary", "");
    if (!policy.equals("local"))
      for (int i = 0; i < rows.length(); i++) {
        JSONObject m = rows.optJSONObject(i);
        if (!AppStore.isModelReady(m)) continue;
        if (primary.equals(m.optString("id"))) models.add(0, m);
        else models.add(m);
      }
    bank =
        BankStore.enabled(ctx)
            || models.isEmpty()
            || ("shot".equals(AppStore.captureMode(ctx)) && vision() == null);
  }

  public void cancel() {
    cancelled = true;
    for (ModelClient client : clients) client.cancel();
    pool.shutdownNow();
  }

  public void finish() {
    pool.shutdown();
  }

  public ModelClient newClient() {
    ModelClient c = factory.get();
    clients.add(c);
    if (cancelled) {
      c.cancel();
      throw new IllegalStateException("已取消");
    }
    return c;
  }

  public JSONObject vision() {
    return imageModel;
  }

  public QuestionMatcher.Match lookup(String question) {
    if (!bank || !QuestionMatcher.complete(question)) return null;
    try (BankStore b = new BankStore(context)) {
      return b.match(question);
    } catch (RuntimeException e) {
      throw new IllegalStateException("无法读取本地题库，请检查存储空间");
    }
  }

  private int limit() {
    return policy.equals("single") ? Math.min(1, models.size()) : models.size();
  }

  public boolean online() {
    return !models.isEmpty();
  }

  // 只展示本次请求实际可能访问的模型和域名，不显示路径、参数及密钥。
  public String recipients() {
    StringBuilder names = new StringBuilder();
    for (int i = 0; i < limit(); i++) {
      JSONObject model = models.get(i);
      String host = android.net.Uri.parse(model.optString("apiUrl")).getHost();
      if (host == null || host.isEmpty()) throw new IllegalStateException("请检查模型接口地址");
      if (i > 0) names.append('\n');
      names.append(model.optString("model")).append(" · ").append(host);
    }
    return names.toString();
  }

  public String prepare(String page) {
    if (cancelled) throw new IllegalStateException("已取消");
    return online() ? recognize(page) : QuestionRecognition.local(page);
  }

  public String recognize(String page) {
    if (models.isEmpty()) throw new IllegalStateException("未找到唯一的本地答案。请检查题目是否完整，或配置并允许使用模型。");
    String reason = "未识别到完整题目";
    for (int i = 0; i < limit(); i++) {
      if (cancelled) break;
      try {
        return QuestionRecognition.recognize(newClient(), models.get(i), page);
      } catch (IllegalStateException err) {
        reason = err.getMessage();
      }
    }
    throw new IllegalStateException(reason);
  }

  private ModelClient.Result request(JSONObject model, String question) {
    ModelClient.Result r = newClient().ask(model, question, prompt);
    // 仅在解析域名失败（尚未送出请求）时重试一次，不重复提交结果未知的计费请求。
    if (r.status == -1 && !cancelled) {
      try {
        Thread.sleep(450);
      } catch (InterruptedException stop) {
        Thread.currentThread().interrupt();
        return r;
      }
      if (!cancelled) r = newClient().ask(model, question, prompt);
    }
    return r;
  }

  public JSONObject answer(String question) throws Exception {
    JSONObject answers = new JSONObject();
    String reason = "没有可用模型";
    boolean parallel = "parallel".equals(policy);
    List<Future<ModelClient.Result>> tasks = new ArrayList<>();
    if (parallel) for (JSONObject m : models) tasks.add(pool.submit(() -> request(m, question)));
    for (int i = 0; i < limit() && !cancelled; i++) {
      JSONObject m = models.get(i);
      ModelClient.Result r =
          parallel ? tasks.get(i).get(95, TimeUnit.SECONDS) : request(m, question);
      if (r.ok) {
        answers.put(m.optString("id"), "【AI 作答】\n" + r.text);
        if (!parallel) break;
      } else reason = m.optString("name") + " · " + r.text;
    }
    if (cancelled) throw new InterruptedException();
    if (answers.length() == 0) throw new IllegalStateException(reason);
    return answers;
  }
}
