package com.xuebutong.app.data;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class AppStore {
  public static final String DEFAULT_PROMPT =
      "请直接给出题目答案。如果是选择题，只返回选项字母（例如A、B、C、D）；如果是填空题，输出完整的答案内容。不要有任何其他解释或文字。";
  private static final String FILE = "xuebutong_v5";
  private static final int HISTORY_MAX = 200;

  private final SharedPreferences prefs;

  public AppStore(Context context) {
    prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    if (!prefs.contains("sealed_models")) {
      String legacy = prefs.getString("models", null);
      if (legacy == null) ensureModels();
      else
        try {
          saveModels(new JSONArray(legacy));
        } catch (Exception ex) {
          locked = true;
        }
    }
  }

  private boolean locked;
  private String lastCipher, lastPlain;

  public boolean recover() {
    if (!locked) return false;
    locked = false;
    if (saveModels(new JSONArray())) return true;
    locked = true;
    return false;
  }

  public boolean locked() {
    return locked;
  }

  public synchronized JSONArray models() {
    try {
      String data = prefs.getString("sealed_models", "");
      if (data.isEmpty()) throw new IllegalStateException();
      if (!data.equals(lastCipher)) {
        lastPlain = Vault.open(data);
        lastCipher = data;
      }
      locked = false;
      return new JSONArray(lastPlain);
    } catch (Exception ex) {
      locked = true;
      return new JSONArray();
    }
  }

  public synchronized boolean saveModels(JSONArray rows) {
    if (locked) return false;
    try {
      String plain = rows.toString(), sealed = Vault.seal(plain);
      if (!plain.equals(Vault.open(sealed))) return false;
      if (!prefs.edit().putString("sealed_models", sealed).remove("models").commit()) return false;
      lastCipher = sealed;
      lastPlain = plain;
      return true;
    } catch (Exception ex) {
      return false;
    }
  }

  public void setFlag(String k, boolean v) {
    prefs.edit().putBoolean(k, v).apply();
  }

  public void set(String k, String v) {
    prefs.edit().putString(k, v).apply();
  }

  public void mark(int i, String flag) {
    JSONArray arr = history();
    JSONObject row = arr.optJSONObject(i);
    if (row != null)
      try {
        row.put(flag, !row.optBoolean(flag));
        prefs.edit().putString("history", arr.toString()).apply();
      } catch (JSONException impossible) {
        throw new IllegalStateException(impossible);
      }
  }

  public int enabledModelCount() {
    JSONArray models = models();
    int count = 0;
    for (int i = 0; i < models.length(); i++) {
      JSONObject model = models.optJSONObject(i);
      if (isModelReady(model)) count++;
    }
    return count;
  }

  public static String captureMode(Context ctx) {
    SharedPreferences prefs = ctx.getSharedPreferences("question_capture", Context.MODE_PRIVATE);
    return "shot".equals(prefs.getString("mode", "learning")) ? "shot" : "learning";
  }

  public static boolean isModelReady(JSONObject model) {
    if (model != null && model.optBoolean("directConfig"))
      return model.optBoolean("enabled")
          && !model.optString("apiKey").trim().isEmpty()
          && !model.optString("model").trim().isEmpty()
          && !model.optString("apiUrl").trim().isEmpty();
    if (model == null
        || !model.optBoolean("enabled")
        || !model.optBoolean("autoDetected")
        || model.optString("apiKey").length() <= 10
        || model.optString("apiUrl").isEmpty()
        || model.optString("model").isEmpty()) return false;
    JSONArray detected = model.optJSONArray("detectedModels");
    if (detected == null) return false;
    for (int i = 0; i < detected.length(); i++) {
      if (model.optString("model").equals(detected.optString(i))) return true;
    }
    return false;
  }

  public String prompt() {
    return prefs.getString("prompt", DEFAULT_PROMPT);
  }

  public void savePrompt(String prompt) {
    prefs.edit().putString("prompt", prompt).apply();
  }

  public void resetAnswerDisplay() {
    prefs
        .edit()
        .putString("windowMode", "small")
        .putString("answerTextColor", "#D4AF37")
        .putInt("answerAlpha", 100)
        .remove("answerSmallPosX")
        .remove("answerSmallPosY")
        .remove("answerLargePosX")
        .remove("answerLargePosY")
        .apply();
  }

  public int intSetting(String key, int fallback) {
    return prefs.getInt(key, fallback);
  }

  public boolean boolSetting(String key, boolean fallback) {
    return prefs.getBoolean(key, fallback);
  }

  public String stringSetting(String key, String fallback) {
    return prefs.getString(key, fallback);
  }

  public void saveAppearance(
      int floatAlpha,
      String floatColor,
      int floatSize,
      int answerAlpha,
      String answerTextColor,
      int vibrationDuration,
      boolean vibrationEnabled) {
    prefs
        .edit()
        .putInt("floatAlpha", floatAlpha)
        .putString("floatColor", floatColor)
        .putInt("floatSize", floatSize)
        .putInt("answerAlpha", answerAlpha)
        .putString("answerTextColor", answerTextColor)
        .putInt("vibrationDuration", vibrationDuration)
        .putBoolean("vibrationEnabled", vibrationEnabled)
        .apply();
  }

  public void saveBubblePosition(int x, int y) {
    prefs.edit().putInt("floatPosX", x).putInt("floatPosY", y).apply();
  }

  public void saveAnswerPosition(String mode, int x, int y) {
    String prefix = "large".equals(mode) ? "answerLarge" : "answerSmall";
    prefs.edit().putInt(prefix + "PosX", x).putInt(prefix + "PosY", y).apply();
  }

  public void addHistory(String question, JSONObject answers) {
    String trimmedQuestion = question == null ? "" : question.trim();
    if (!boolSetting("save_history", true)) return;
    String storedQuestion = trimmedQuestion;
    JSONObject previous = null;
    JSONArray current = history();
    JSONArray history = new JSONArray();
    for (int i = 0; i < current.length(); i++) {
      JSONObject existing = current.optJSONObject(i);
      if (existing == null) continue;
      if (storedQuestion.equals(existing.optString("q").trim())) {
        previous = existing;
        continue;
      }
      history.put(existing);
    }
    JSONObject item = new JSONObject();
    try {
      if (previous != null) {
        item.put("star", previous.optBoolean("star"));
        item.put("wrong", previous.optBoolean("wrong"));
      }
      item.put("q", storedQuestion);
      item.put("a", answers);
      item.put("timestamp", System.currentTimeMillis());
      item.put("time", java.text.DateFormat.getDateTimeInstance().format(new java.util.Date()));
      history.put(item);
      while (history.length()
          > Integer.parseInt(stringSetting("history_limit", "" + HISTORY_MAX))) {
        JSONArray trimmed = new JSONArray();
        boolean removed = false;
        for (int i = 0; i < history.length(); i++) {
          JSONObject h = history.optJSONObject(i);
          if (!removed && !h.optBoolean("star") && !h.optBoolean("wrong")) {
            removed = true;
            continue;
          }
          trimmed.put(h);
        }
        if (!removed) break;
        history = trimmed;
      }
      prefs.edit().putString("history", history.toString()).apply();
    } catch (JSONException ignored) {
    }
  }

  public boolean deleteHistoryAt(int index) {
    JSONArray current = history();
    if (index < 0 || index >= current.length()) return false;
    JSONArray next = new JSONArray();
    for (int i = 0; i < current.length(); i++) {
      if (i != index) next.put(current.opt(i));
    }
    prefs.edit().putString("history", next.toString()).apply();
    return true;
  }

  public JSONArray history() {
    try {
      return new JSONArray(prefs.getString("history", "[]"));
    } catch (JSONException ignored) {
      return new JSONArray();
    }
  }

  public void clearHistory() {
    prefs.edit().remove("history").apply();
  }

  private void ensureModels() {
    if (prefs.contains("models")) return;
    JSONArray defaults = new JSONArray();
    defaults.put(
        model("deepseek", "DeepSeek", false, "https://api.deepseek.com/v1/chat/completions", ""));
    defaults.put(
        model(
            "qwen",
            "千问",
            false,
            "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
            ""));
    defaults.put(
        model("zhipu", "智谱", false, "https://open.bigmodel.cn/api/paas/v4/chat/completions", ""));
    defaults.put(
        model(
            "doubao",
            "豆包2.0 Pro",
            false,
            "https://ark.cn-beijing.volces.com/api/v3/responses",
            ""));
    saveModels(defaults);
  }

  private JSONObject model(String id, String name, boolean enabled, String url, String model) {
    JSONObject value = new JSONObject();
    try {
      value.put("id", id);
      value.put("name", name);
      value.put("enabled", enabled);
      value.put("apiKey", "");
      value.put("apiUrl", url);
      value.put("model", model);
    } catch (JSONException ignored) {
    }
    return value;
  }
}
