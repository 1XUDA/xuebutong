package com.xuebutong.app;

import android.app.AlertDialog;
import android.app.Dialog;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import com.xuebutong.app.net.ModelDiscoveryClient;
import com.xuebutong.app.net.ModelDiscoveryClient.Vision;
import com.xuebutong.app.net.VisionProbe;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.json.JSONObject;

/** 一次编辑只向当前 HTTPS 地址取列表。所有回调都要核对表单版本。 */
final class ModelChoices {
  static final class Cache {
    private byte[] identity;
    private ModelDiscoveryClient.Result catalog;
    private final Map<String, Vision> checks = new HashMap<>();
    private final Map<String, Vision> savedDeclarations = new HashMap<>();

    private void bind(String id, String url, String key) {
      try {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        byte[] fingerprint =
            sha.digest((id + "\n" + url + "\n" + key).getBytes(StandardCharsets.UTF_8));
        if (!Arrays.equals(identity, fingerprint)) {
          identity = fingerprint;
          catalog = null;
          checks.clear();
          savedDeclarations.clear();
        }
      } catch (java.security.NoSuchAlgorithmException impossible) {
        throw new AssertionError(impossible);
      }
    }

    private Vision capability(String model) {
      Vision checked = checks.get(model);
      if (checked != null) return checked;
      if (catalog == null) return savedDeclarations.getOrDefault(model, Vision.UNKNOWN);
      return catalog.capabilities.getOrDefault(model, Vision.UNKNOWN);
    }
  }

  private final MainActivity host;
  private final Dialog form;
  private final String provider;
  private final EditText endpoint, key, text, image;
  private final TextView status, textState, imageState, refresh, textButton, imageButton;
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final Cache cache;
  private final Runnable autoRead = () -> load(null);
  private ModelDiscoveryClient request;
  private VisionProbe probe;
  private EditText pendingChoice;
  private AlertDialog popup;
  private int generation;

  ModelChoices(
      MainActivity host,
      Dialog form,
      String provider,
      Cache cache,
      EditText endpoint,
      EditText key,
      LinearLayout body,
      EditText text,
      EditText image,
      JSONObject saved) {
    this.host = host;
    this.form = form;
    this.provider = provider;
    this.endpoint = endpoint;
    this.key = key;
    this.text = text;
    this.image = image;
    this.cache = cache;
    cache.bind(provider, url(), token());
    if (ready() && saved.has("imageChecks")) {
      JSONObject records = saved.optJSONObject("imageChecks");
      if (records != null)
        for (String name : new String[] {model(text), model(image)}) {
          if (name.isEmpty() || !records.has(name)) continue;
          String record = records.optString(name);
          if ("VERIFIED".equals(record)) cache.checks.putIfAbsent(name, Vision.VERIFIED);
          if ("NO".equals(record)) cache.savedDeclarations.put(name, Vision.NO);
          if ("YES".equals(record)) cache.savedDeclarations.put(name, Vision.YES);
        }
    }

    LinearLayout bar = host.horizontal();
    bar.setGravity(Gravity.CENTER_VERTICAL);
    status = host.text("", 12, host.MUTED);
    status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    bar.addView(status, host.weighted());
    refresh = action("获取列表", () -> load(null));
    bar.addView(refresh);
    int first = body.indexOfChild((View) text.getParent());
    body.addView(bar, first, host.matchWrap());

    textButton = addChooser(text, "选择文字模型");
    imageButton = addChooser(image, "选择截图模型");
    textState = addState(body, text);
    imageState = addState(body, image);
    displayCatalog();
    renderStates();

    watch(key, this::changed);
    watch(endpoint, this::changed);
    watch(text, this::renderStates);
    watch(image, this::renderStates);
    form.setOnDismissListener(d -> cancel());
    form.getWindow()
        .getDecorView()
        .addOnAttachStateChangeListener(
            new View.OnAttachStateChangeListener() {
              public void onViewAttachedToWindow(View v) {}

              public void onViewDetachedFromWindow(View v) {
                cancel();
              }
            });
  }

  private TextView action(String caption, Runnable onClick) {
    TextView t = host.centered(caption, 13, host.RED);
    t.setMinHeight(host.dp(40));
    t.setPadding(host.dp(8), 0, host.dp(5), 0);
    t.setOnClickListener(v -> onClick.run());
    return t;
  }

  private TextView addChooser(EditText field, String label) {
    LinearLayout line = (LinearLayout) field.getParent();
    line.getChildAt(0).getLayoutParams().width = host.dp(65);
    TextView choose =
        action(
            "选择 ›",
            () -> {
              if (cache.catalog != null) showChoices(field);
              else load(field);
            });
    choose.setContentDescription(label);
    line.addView(choose);
    return choose;
  }

  private TextView addState(LinearLayout body, EditText field) {
    LinearLayout line = host.horizontal();
    line.setGravity(Gravity.CENTER_VERTICAL);
    TextView state = host.text("", 12, host.MUTED);
    line.addView(state, host.weighted());
    TextView button = action("验证识图", () -> confirmProbe(field));
    button.setContentDescription(field == text ? "验证文字模型的识图能力" : "验证截图模型的识图能力");
    line.addView(button);
    body.addView(line, body.indexOfChild((View) field.getParent()) + 1, host.matchWrap());
    return state;
  }

  private static void watch(EditText field, Runnable callback) {
    field.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

          public void onTextChanged(CharSequence s, int a, int b, int c) {}

          public void afterTextChanged(Editable value) {
            callback.run();
          }
        });
  }

  private String url() {
    return ModelDiscoveryClient.chatUrl(endpoint.getText().toString());
  }

  private String token() {
    return key.getText().toString().trim();
  }

  private static String model(EditText field) {
    return field.getText().toString().trim();
  }

  private boolean ready() {
    return !url().isEmpty() && token().matches("[!-~]+");
  }

  private boolean active(int id) {
    return id == generation && form.isShowing() && !host.isFinishing() && !host.isDestroyed();
  }

  private void cancel() {
    generation++;
    ui.removeCallbacks(autoRead);
    if (request != null) request.cancel();
    if (probe != null) probe.cancel();
    if (popup != null && popup.isShowing()) popup.dismiss();
    pendingChoice = null;
    request = null;
    probe = null;
    popup = null;
  }

  private void changed() {
    cancel();
    cache.bind(provider, url(), token());
    displayCatalog();
    renderStates();
    if (ready() && cache.catalog == null) {
      status.setText("输入完成后自动读取…");
      ui.postDelayed(autoRead, 950);
    }
  }

  private void displayCatalog() {
    refresh.setEnabled(request == null);
    refresh.setText(request != null ? "获取中…" : cache.catalog == null ? "获取列表" : "刷新列表");
    status.setTextColor(host.MUTED);
    if (request != null) status.setText("正在读取模型列表…");
    else if (cache.catalog != null) {
      int n = 0;
      for (String name : cache.catalog.models) {
        Vision v = cache.capability(name);
        if (v == Vision.YES || v == Vision.VERIFIED) n++;
      }
      status.setText(n > 0
          ? host.getString(R.string.catalog_with_images, cache.catalog.models.size(), n)
          : host.getString(R.string.catalog_count, cache.catalog.models.size()));
      status.setTextColor(host.GREEN);
    } else status.setText(ready() ? "点「选择」读取模型" : "填写地址和 Key 后自动读取");
  }

  private void renderStates() {
    render(text, textState);
    render(image, imageState);
    boolean busy = probe != null;
    textButton.setEnabled(!busy);
    imageButton.setEnabled(!busy);
    refresh.setEnabled(!busy && request == null);
  }

  private void render(EditText field, TextView label) {
    String name = model(field);
    LinearLayout row = (LinearLayout) label.getParent();
    row.setVisibility(name.isEmpty() || !ready() ? View.GONE : View.VISIBLE);
    TextView verify = (TextView) row.getChildAt(1);
    verify.setEnabled(probe == null && request == null);
    verify.setAlpha(verify.isEnabled() ? 1f : 0.45f);
    Vision v = cache.capability(name);
    String prefix =
        cache.catalog != null
                && !cache.catalog.capabilities.containsKey(name)
                && !cache.checks.containsKey(name)
            ? "未在列表中 · "
            : "";
    String detail = prefix + (v == Vision.YES ? "支持识图 · 接口声明" : v.label);
    label.setText(detail);
    label.setTextColor(
        v == Vision.VERIFIED || v == Vision.YES
            ? host.GREEN
            : v == Vision.NO ? host.ORANGE : host.MUTED);
  }

  // 和对应供应商、地址、密钥一起加密保存，只保留两个选中模型的已知能力。
  void saveChecks(JSONObject saved) throws org.json.JSONException {
    JSONObject records = new JSONObject();
    for (String name : new String[] {model(text), model(image)}) {
      Vision capability = cache.capability(name);
      if (!name.isEmpty() && capability != Vision.UNKNOWN) records.put(name, capability.name());
    }
    saved.put("imageChecks", records);
  }

  boolean isTesting() {
    return probe != null;
  }

  boolean unsupportedImage() {
    return !model(image).isEmpty() && cache.capability(model(image)) == Vision.NO;
  }

  private void load(EditText choose) {
    ui.removeCallbacks(autoRead);
    if (!active(generation) || probe != null) return;
    if (!ready()) {
      status.setTextColor(host.RED);
      status.setText(R.string.invalid_catalog_config);
      return;
    }
    pendingChoice = choose;
    if (request != null) return;
    final String address = url(), secret = token();
    int id = generation;
    ModelDiscoveryClient client = new ModelDiscoveryClient();
    request = client;
    displayCatalog();
    renderStates();
    host.executor.execute(
        () -> {
          ModelDiscoveryClient.Result result = client.discover(provider, address, secret);
          ui.post(
              () -> {
                if (!active(id)
                    || request != client
                    || !address.equals(url())
                    || !secret.equals(token())) return;
                request = null;
                EditText target = pendingChoice;
                pendingChoice = null;
                if (result.ok) cache.catalog = result;
                displayCatalog();
                renderStates();
                if (!result.ok) {
                  status.setTextColor(host.ORANGE);
                  String tip = result.message + (cache.catalog == null ? "，可手填 ID" : "，保留原列表");
                  status.setText(tip);
                } else if (target != null) showChoices(target);
              });
        });
  }

  private void showChoices(EditText target) {
    if (cache.catalog == null || !active(generation)) return;
    boolean forImage = target == image;
    String current = model(target);
    List<String> ordered = new ArrayList<>(cache.catalog.models);
    if (forImage) ordered.sort(Comparator.comparingInt(n -> cache.capability(n).ordinal()));
    LinearLayout panel = host.vertical();
    panel.setPadding(host.dp(18), host.dp(10), host.dp(18), 0);
    EditText search = host.input("搜索模型名称或 ID", false);
    search.setSingleLine(true);
    panel.addView(search, host.matchWrap());
    TextView note =
        host.text(forImage ? "优先列出支持识图的模型。未知项可选后验证。" : "模型权限和计费以供应商为准。", 12, host.MUTED);
    panel.addView(note, host.margins(host.matchWrap(), 0, host.dp(8), 0, host.dp(4)));
    ListView list = new ListView(host);
    list.setDividerHeight(0);
    List<String> visible = new ArrayList<>(ordered);
    BaseAdapter adapter =
        new BaseAdapter() {
          public int getCount() {
            return visible.size();
          }

          public String getItem(int i) {
            return visible.get(i);
          }

          public long getItemId(int i) {
            return i;
          }

          public boolean areAllItemsEnabled() {
            return false;
          }

          public boolean isEnabled(int i) {
            return !forImage || cache.capability(getItem(i)) != Vision.NO;
          }

          public View getView(int i, View old, ViewGroup parent) {
            LinearLayout row;
            if (old == null) {
              row = host.vertical();
              row.setPadding(host.dp(10), host.dp(9), host.dp(10), host.dp(9));
              row.addView(host.text("", 15, host.INK), host.matchWrap());
              row.addView(host.text("", 12, host.MUTED), host.matchWrap());
            } else row = (LinearLayout) old;
            String name = getItem(i);
            boolean selected = name.equals(current);
            row.setBackground(
                host.roundRect(selected ? (host.dark ? 0xff462833 : 0xfffff1f1) : 0x00000000, 8));
            TextView title = (TextView) row.getChildAt(0),
                description = (TextView) row.getChildAt(1);
            title.setText(name);
            title.setTextColor(selected ? host.RED : host.INK);
            Vision ability = cache.capability(name);
            description.setText(selected
                ? host.getString(R.string.selected_capability, ability.label) : ability.label);
            description.setTextColor(
                ability == Vision.YES || ability == Vision.VERIFIED ? host.GREEN : host.MUTED);
            row.setAlpha(isEnabled(i) ? 1f : 0.5f);
            return row;
          }
        };
    list.setAdapter(adapter);
    panel.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
    watch(
        search,
        () -> {
          String filter = model(search).toLowerCase(Locale.ROOT);
          visible.clear();
          for (String item : ordered)
            if (item.toLowerCase(Locale.ROOT).contains(filter)) visible.add(item);
          adapter.notifyDataSetChanged();
          note.setText(
              visible.isEmpty()
                  ? host.getString(R.string.no_matches)
                  : host.getString(R.string.catalog_filter, visible.size()));
          list.setSelection(0);
        });
    AlertDialog.Builder builder =
        new AlertDialog.Builder(host)
            .setTitle(forImage ? "选择截图模型" : "选择文字模型")
            .setView(panel)
            .setNegativeButton("取消", null);
    if (forImage) builder.setNeutralButton("不使用截图模型", (d, w) -> image.setText(""));
    AlertDialog chooser = builder.create();
    popup = chooser;
    list.setOnItemClickListener(
        (parent, view, i, item) -> {
          if (!adapter.isEnabled(i)) return;
          target.setText(visible.get(i));
          chooser.dismiss();
        });
    chooser.show();
    chooser
        .getWindow()
        .setSoftInputMode(
            android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    chooser.getWindow().setLayout(-1, -2);
    list.setLayoutParams(
        new LinearLayout.LayoutParams(
            -1,
            Math.min(
                host.dp(292),
                Math.round(host.getResources().getDisplayMetrics().heightPixels * 0.39f))));
    if (!forImage) list.setSelection(Math.max(0, ordered.indexOf(current)));
  }

  private void confirmProbe(EditText field) {
    if (!ready() || probe != null || request != null || model(field).isEmpty()) return;
    String name = model(field);
    popup =
        new AlertDialog.Builder(host)
            .setTitle("验证识图能力")
            .setMessage(
                name
                    + "\n"
                    + ModelPanel.origin(url())
                    + "\n\n发送一张应用生成的随机色块图，不读取屏幕或相册。只请求一次，供应商可能收费。")
            .setNegativeButton("取消", null)
            .setPositiveButton("发送测试图", (d, w) -> runProbe(field, name))
            .show();
  }

  private void runProbe(EditText field, String name) {
    if (!active(generation) || !name.equals(model(field)) || !ready()) return;
    ui.removeCallbacks(autoRead);
    int id = generation;
    JSONObject cfg =
        host.json(
            "apiUrl",
            url(),
            "apiKey",
            token(),
            "id",
            provider,
            "model",
            name,
            "directConfig",
            true);
    VisionProbe check = new VisionProbe();
    probe = check;
    renderStates();
    status.setTextColor(host.MUTED);
    status.setText("正在验证识图能力…");
    host.executor.execute(
        () -> {
          VisionProbe.Outcome result = check.run(cfg);
          ui.post(
              () -> {
                if (!active(id) || probe != check) return;
                probe = null;
                if (result.vision != Vision.UNKNOWN) cache.checks.put(name, result.vision);
                displayCatalog();
                renderStates();
                if (!model(field).equals(name)) return;
                AlertDialog.Builder report =
                    new AlertDialog.Builder(host)
                        .setTitle(
                            result.vision == Vision.VERIFIED
                                ? "识图验证通过"
                                : result.vision == Vision.NO ? "不支持识图" : "暂未确认识图能力")
                        .setMessage(name + "\n" + result.message)
                        .setNegativeButton("关闭", null);
                if (result.vision == Vision.VERIFIED && !name.equals(model(image)))
                  report.setPositiveButton("设为截图模型", (d, w) -> image.setText(name));
                if (result.vision == Vision.NO && name.equals(model(image)))
                  report.setPositiveButton("清空截图模型", (d, w) -> image.setText(""));
                popup = report.show();
              });
        });
  }
}
