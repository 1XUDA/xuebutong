package com.xuebutong.app.net;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

public final class ModelDiscoveryClient {
  private volatile boolean cancelled;
  private volatile HttpURLConnection pending;

  public void cancel() {
    cancelled = true;
    HttpURLConnection active = pending;
    if (active != null) new Thread(active::disconnect, "cancel-catalog").start();
  }

  public Result discover(String provider, String endpoint, String apiKey) {
    if (apiKey == null || apiKey.isEmpty() || !apiKey.matches("[!-~]+"))
      return Result.failure("请检查 Key 中的空格或换行");
    String modelsUrl = modelsUrl(endpoint, provider);
    if (modelsUrl.isEmpty()) return Result.failure("请填写有效的 HTTPS 接口地址");

    HttpURLConnection connection = null;
    try {
      connection = (HttpURLConnection) new URL(modelsUrl).openConnection();
      pending = connection;
      if (cancelled) return Result.failure("已取消");
      connection.setUseCaches(false);
      connection.setRequestMethod("GET");
      connection.setInstanceFollowRedirects(false);
      connection.setConnectTimeout(15000);
      connection.setReadTimeout(15000);
      connection.setRequestProperty("Authorization", "Bearer " + apiKey);
      connection.setRequestProperty("Accept", "application/json");
      connection.setRequestProperty(
          "User-Agent", "XueBuTong-Android/" + com.xuebutong.app.BuildConfig.VERSION_NAME);

      int status = connection.getResponseCode();
      if (status < 200 || status >= 300) return Result.failure(errorMessage(status));
      String raw = read(connection.getInputStream());
      return parse(provider, raw, apiKey);
    } catch (java.net.SocketTimeoutException e) {
      return Result.failure("读取超时，请重试");
    } catch (org.json.JSONException e) {
      return Result.failure("接口未返回标准模型列表");
    } catch (Exception error) {
      return Result.failure("读取失败，请检查接口和网络");
    } finally {
      pending = null;
      if (connection != null) connection.disconnect();
    }
  }

  static String errorMessage(int status) {
    if (status == 401 || status == 403) return "请检查 Key 和模型列表权限";
    if (status == 404 || status == 405) return "该地址未提供模型列表";
    if (status == 429) return "请求过于频繁，请稍后重试";
    if (status >= 300 && status < 400) return "接口要求跳转，已停止发送密钥";
    return "暂时无法获取列表 (HTTP " + status + ")";
  }

  public static String chatUrl(String entry) {
    String s = validUrl(entry);
    if (s.isEmpty()) return "";
    String lower = URI.create(s).getRawPath().toLowerCase(Locale.ROOT);
    if (lower.endsWith("/models")) s = s.substring(0, s.length() - 7);
    if (lower.endsWith("/completions") && !lower.endsWith("/chat/completions"))
      s = s.substring(0, s.length() - 12);
    return lower.endsWith("/responses") || lower.endsWith("/chat/completions")
        ? s
        : s + "/chat/completions";
  }

  private static String validUrl(String entry) {
    String s = entry == null ? "" : entry.trim();
    try {
      URI u = new URI(s);
      if (!"https".equalsIgnoreCase(u.getScheme())
          || u.getHost() == null
          || u.getUserInfo() != null
          || u.getQuery() != null
          || u.getFragment() != null
          || u.getPort() > 65535
          || u.getPort() == 0) return "";
      while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
      return s;
    } catch (Exception ignored) {
      return "";
    }
  }

  static String modelsUrl(String apiUrl, String providerId) {
    String value = validUrl(apiUrl);
    if (value.isEmpty()) return "";
    String lower = URI.create(value).getRawPath().toLowerCase(Locale.ROOT);
    if (lower.endsWith("/models")) return value;
    for (String suffix : new String[] {"/chat/completions", "/responses", "/completions"}) {
      if (lower.endsWith(suffix))
        return value.substring(0, value.length() - suffix.length()) + "/models";
    }
    return value + "/models";
  }

  static String selectModel(String providerId, String currentModel, List<String> models) {
    List<String> usable = rankTextModels(providerId, models);
    if (usable.isEmpty()) return "";

    for (String model : usable) {
      if (!currentModel.isEmpty() && model.equalsIgnoreCase(currentModel)) return model;
    }

    return usable.get(0);
  }

  static List<String> rankTextModels(String providerId, List<String> models) {
    List<String> usable = new ArrayList<>();
    for (String model : models) {
      if (isTextModel(model)) usable.add(model);
    }
    Collections.sort(
        usable,
        (left, right) -> Integer.compare(score(providerId, right), score(providerId, left)));
    return usable;
  }

  private static int score(String providerId, String model) {
    String id = providerId == null ? "" : providerId.toLowerCase(Locale.ROOT);
    String name = model.toLowerCase(Locale.ROOT);
    int score = 0;

    if (name.contains("latest")) score += 80;
    if (name.contains("chat")) score += 60;
    if (name.contains("instruct")) score += 40;
    if (name.contains("preview") || name.contains("beta")) score -= 40;
    if (name.contains("vision") || name.contains("-vl")) score -= 80;
    if (name.contains("coder") || name.contains("math")) score -= 120;

    if ("deepseek".equals(id)) {
      if ("deepseek-chat".equals(name)) score += 1000;
      else if ("deepseek-reasoner".equals(name)) score += 800;
      else if (name.contains("deepseek")) score += 500;
    } else if ("qwen".equals(id)) {
      if ("qwen-max-latest".equals(name)) score += 1000;
      else if (name.contains("max")) score += 750;
      else if (name.contains("plus")) score += 600;
      else if (name.contains("turbo")) score += 400;
      if (name.contains("qwen")) score += 250;
    } else if ("zhipu".equals(id)) {
      if (name.startsWith("glm-5")) score += 1000;
      else if (name.startsWith("glm-4.5")) score += 850;
      else if (name.contains("plus")) score += 700;
      else if (name.startsWith("glm-4")) score += 550;
      if (name.contains("glm")) score += 200;
    } else if ("doubao".equals(id)) {
      if (name.contains("pro")) score += 900;
      else if (name.contains("seed")) score += 750;
      else if (name.contains("lite")) score += 400;
      if (name.contains("doubao")) score += 250;
    }
    return score;
  }

  private static boolean isTextModel(String model) {
    if (model == null || model.trim().isEmpty()) return false;
    String name = model.toLowerCase(Locale.ROOT);
    for (String excluded :
        new String[] {
          "embedding", "rerank", "moderation", "whisper", "speech",
          "audio", "tts", "image", "video", "ocr"
        }) {
      if (name.contains(excluded)) return false;
    }
    return true;
  }

  public enum Vision {
    VERIFIED("识图已验证"),
    YES("支持识图"),
    UNKNOWN("识图未知"),
    NO("不支持识图");
    public final String label;

    Vision(String label) {
      this.label = label;
    }
  }

  // 接口的输入类型是证据。名称含 VL、vision 或 image 都不能证明有图片输入能力。
  static Vision vision(JSONObject row) {
    if (row == null) return Vision.UNKNOWN;
    JSONObject caps = row.optJSONObject("capabilities");
    JSONObject arch = row.optJSONObject("architecture");
    JSONObject modes = row.optJSONObject("modalities");
    Vision found = Vision.UNKNOWN;
    for (JSONObject source : new JSONObject[] {row, arch, caps, modes}) {
      if (source == null) continue;
      for (String k :
          new String[] {
            "supports_vision",
            "supports_image_input",
            "supportsVision",
            "supportsImageInput",
            "vision",
            "image_input"
          }) {
        Object v = source.opt(k);
        if (v instanceof Boolean) found = combine(found, (Boolean) v ? Vision.YES : Vision.NO);
      }
      JSONArray input = source.optJSONArray("input_modalities");
      if (input == null) input = source.optJSONArray("inputModalities");
      if (input == null && source == modes) input = modes.optJSONArray("input");
      if (input != null && input.length() > 0) {
        boolean text = false, image = false;
        for (int i = 0; i < input.length(); i++) {
          String item = input.optString(i).toLowerCase(Locale.ROOT);
          if ("image".equals(item) || "input_image".equals(item) || "image_url".equals(item))
            image = true;
          if ("text".equals(item)) text = true;
        }
        if (image || text) found = combine(found, image ? Vision.YES : Vision.NO);
      }
    }
    JSONArray flags = row.optJSONArray("capabilities");
    if (flags != null)
      for (int i = 0; i < flags.length(); i++)
        if ("vision".equalsIgnoreCase(flags.optString(i))
            || "image_input".equalsIgnoreCase(flags.optString(i)))
          found = combine(found, Vision.YES);
    return found;
  }

  private static Vision combine(Vision previous, Vision next) {
    if (previous == Vision.UNKNOWN) return next;
    if (next == Vision.UNKNOWN || next == previous) return previous;
    return Vision.UNKNOWN;
  }

  static Result parse(String provider, String raw, String key) throws org.json.JSONException {
    Map<String, Vision> values = new LinkedHashMap<>();
    if (raw.trim().startsWith("[")) collect(new JSONArray(raw), values, key);
    else {
      JSONObject body = new JSONObject(raw);
      for (JSONObject data : new JSONObject[] {body, body.optJSONObject("data")}) {
        if (data == null) continue;
        for (String field : new String[] {"data", "models", "items"})
          collect(data.optJSONArray(field), values, key);
      }
    }
    if (values.isEmpty()) return Result.failure("未找到可选对话模型");
    List<String> models = new ArrayList<>(values.keySet());
    Collections.sort(models, (a, b) -> Integer.compare(score(provider, b), score(provider, a)));
    return new Result(true, models, values, "");
  }

  private static void collect(JSONArray array, Map<String, Vision> values, String key) {
    if (array == null) return;
    for (int i = 0; i < array.length(); i++) {
      Object item = array.opt(i);
      JSONObject object = array.optJSONObject(i);
      String id = item instanceof String ? ((String) item).trim() : "";
      if (object != null) {
        for (String field : new String[] {"id", "model", "model_id", "modelId", "name"}) {
          Object value = object.opt(field);
          if (!(value instanceof String)) continue;
          id = ((String) value).trim();
          if (!id.isEmpty()) break;
        }
      }
      if (id.isEmpty()
          || id.length() > 256
          || id.matches("(?s).*[\\p{Cntrl}\\p{Cf}].*")
          || (key.length() >= 6 && id.contains(key))) continue;
      Vision ability = vision(object);
      if (!isTextModel(id) && ability != Vision.YES && !id.toLowerCase(Locale.ROOT).contains("ocr"))
        continue;
      values.put(id, combine(values.getOrDefault(id, Vision.UNKNOWN), ability));
    }
  }

  private String read(InputStream stream) throws Exception {
    if (stream == null) return "";
    StringBuilder value = new StringBuilder();
    try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
      char[] buf = new char[8192];
      int n;
      while ((n = reader.read(buf)) != -1) {
        if (cancelled || value.length() + n > 4194304) throw new java.io.IOException();
        value.append(buf, 0, n);
      }
    }
    return value.toString();
  }

  public static final class Result {
    public final boolean ok;
    public final List<String> models;
    public final Map<String, Vision> capabilities;
    public final String message;

    private Result(boolean ok, List<String> models, Map<String, Vision> abilities, String message) {
      this.ok = ok;
      this.models = Collections.unmodifiableList(models);
      this.capabilities = Collections.unmodifiableMap(abilities);
      this.message = message;
    }

    static Result failure(String message) {
      return new Result(false, Collections.emptyList(), Collections.emptyMap(), message);
    }
  }
}
