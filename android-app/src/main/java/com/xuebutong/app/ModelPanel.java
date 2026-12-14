package com.xuebutong.app;

import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import com.xuebutong.app.data.AppStore;
import com.xuebutong.app.data.Providers;
import com.xuebutong.app.net.ModelDiscoveryClient;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class ModelPanel {
  private final MainActivity host;
  private final ModelChoices.Cache cache = new ModelChoices.Cache();

  ModelPanel(MainActivity host) {
    this.host = host;
  }

  void showModelManager() {
    JSONArray rows = host.store.models();
    if (host.store.locked()) {
      new AlertDialog.Builder(host)
          .setTitle("无法解锁模型配置")
          .setMessage("请先解锁手机并重启应用。若设备密钥已经失效，可重建配置。重建后需重新输入所有模型密钥，本机题库和记录不受影响。")
          .setNegativeButton("保留配置", null)
          .setPositiveButton(
              "重建配置",
              (d, w) -> {
                if (host.store.recover()) {
                  host.resetConsent();
                  host.refreshStatus();
                  showModelManager();
                } else host.toast("密钥库仍不可用，已保留原配置");
              })
          .show();
      return;
    }
    String id =
        host.getSharedPreferences("provider_ui", host.MODE_PRIVATE).getString("last_provider", "");
    if (id.isEmpty() || Providers.find(rows, id) == null) {
      id = "deepseek";
      for (int i = 0; i < rows.length(); i++) {
        JSONObject row = rows.optJSONObject(i);
        if (AppStore.isModelReady(row)) {
          id = row.optString("id");
          break;
        }
      }
    }
    showModelManager(id);
  }

  private void showModelManager(String selected) {
    showModelManager(selected, -1);
  }

  private void showModelManager(String selected, int previousScroll) {
    JSONArray rows = host.store.models();
    Providers preset = Providers.get(selected);
    JSONObject saved = Providers.find(rows, selected);
    JSONObject row = saved == null ? new JSONObject() : saved;
    boolean custom = preset.url.isEmpty();
    final boolean[] formDirty = {false};
    Dialog dialog = new Dialog(host);
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    LinearLayout shell = host.vertical();
    shell.setBackgroundColor(host.BACKGROUND);
    TextView header = host.text("‹    模型与 API", 20, host.INK);
    header.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    header.setPadding(host.dp(18), host.dp(12), host.dp(18), host.dp(14));
    header.setOnClickListener(v -> confirmDiscard(formDirty[0], dialog::dismiss));
    shell.addView(header, host.matchWrap());
    ScrollView scroll = new ScrollView(host);
    LinearLayout body = host.vertical();
    body.setPadding(host.dp(14), 0, host.dp(14), host.dp(20));
    scroll.addView(body);
    LinearLayout card = host.vertical();
    card.setPadding(host.dp(14), host.dp(12), host.dp(14), host.dp(10));
    card.setBackground(host.roundRect(host.SURFACE, 14, host.LINE, 1));
    LinearLayout cap = host.horizontal();
    cap.setGravity(Gravity.CENTER_VERTICAL);
    TextView heading = host.text("模型供应商", 16, host.INK);
    heading.setTypeface(null, Typeface.BOLD);
    cap.addView(heading, host.weighted());
    TextView change = host.text("切换供应商  ›", 13, host.RED);
    change.setMinHeight(host.dp(38));
    change.setGravity(Gravity.CENTER);
    cap.addView(change);
    card.addView(cap, host.matchWrap());
    String[] order = {
      "deepseek", "qwen", "openai", "zhipu", "doubao", "moonshot", "siliconflow", "hunyuan"
    };
    final View[] selectedItem = {null};
    java.util.Set<String> shown = new java.util.HashSet<>();
    for (String id : order) {
      shown.add(id);
      Providers p = Providers.get(id);
      JSONObject configured = Providers.find(rows, id);
      View item =
          providerRow(
              p.name,
              configurationState(configured),
              providerIcon(id),
              id.equals(selected),
              () -> {
                if (!id.equals(selected))
                  confirmDiscard(
                      formDirty[0],
                      () -> {
                        dialog.dismiss();
                        showModelManager(id);
                      });
              });
      card.addView(item, host.matchWrap());
      if (id.equals(selected)) selectedItem[0] = item;
    }
    for (int i = 0; i < rows.length(); i++) {
      JSONObject customRow = rows.optJSONObject(i);
      if (customRow == null) continue;
      String id = customRow.optString("id");
      if (id.isEmpty() || shown.contains(id)) continue;
      shown.add(id);
      View item =
          providerRow(
              nonempty(customRow.optString("name"), "自定义接口"),
              configurationState(customRow),
              R.drawable.ui_layers,
              id.equals(selected),
              () -> {
                if (!id.equals(selected))
                  confirmDiscard(
                      formDirty[0],
                      () -> {
                        dialog.dismiss();
                        showModelManager(id);
                      });
              });
      card.addView(item, host.matchWrap());
      if (id.equals(selected)) selectedItem[0] = item;
    }
    if (custom && selectedItem[0] == null) {
      View draft = providerRow("自定义兼容接口", "正在新增", R.drawable.ui_layers, true, () -> {});
      selectedItem[0] = draft;
      card.addView(draft, host.matchWrap());
    }
    TextView addCustom = host.text("＋  新增自定义接口", 13, host.RED);
    addCustom.setPadding(host.dp(10), host.dp(12), host.dp(10), host.dp(8));
    addCustom.setOnClickListener(
        v ->
            confirmDiscard(
                formDirty[0],
                () -> {
                  dialog.dismiss();
                  showModelManager("custom-" + java.util.UUID.randomUUID());
                }));
    card.addView(addCustom, host.matchWrap());
    Runnable expand =
        () -> {
          boolean open = addCustom.getVisibility() != View.VISIBLE;
          for (int i = 1; i < card.getChildCount(); i++) {
            View child = card.getChildAt(i);
            child.setVisibility(open || child == selectedItem[0] ? View.VISIBLE : View.GONE);
          }
          change.setText(open ? "收起  ∧" : "切换或新增  ›");
        };
    expand.run();
    cap.setOnClickListener(v -> expand.run());
    if (selectedItem[0] != null) selectedItem[0].setOnClickListener(v -> expand.run());
    body.addView(card, host.matchWrap());
    LinearLayout info = host.vertical();
    info.setPadding(host.dp(14), host.dp(12), host.dp(14), host.dp(12));
    info.setBackground(host.roundRect(host.SURFACE, 14, host.LINE, 1));
    TextView subtitle = host.text("API 密钥配置", 16, host.INK);
    subtitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    info.addView(subtitle);
    info.addView(
        host.text("输入 Key 后会自动向下方地址获取模型列表。", 12, host.MUTED),
        host.margins(host.matchWrap(), 0, host.dp(4), 0, host.dp(4)));
    TextView configStatus =
        host.text(
            configurationState(row), 12, AppStore.isModelReady(row) ? host.GREEN : host.MUTED);
    info.addView(configStatus, host.margins(host.matchWrap(), 0, host.dp(4), 0, host.dp(4)));
    EditText displayName = custom ? compactField(info, "配置名称", row.optString("name"), false) : null;
    EditText endpoint =
        compactField(info, "接口地址", nonempty(row.optString("apiUrl"), preset.url), false);
    EditText key = compactField(info, "API Key", row.optString("apiKey"), true);
    guardEndpoint(endpoint, key, info, preset.url);
    body.addView(info, host.margins(host.matchWrap(), 0, host.dp(12), 0, 0));
    LinearLayout parameters = host.vertical();
    parameters.setPadding(host.dp(14), host.dp(12), host.dp(14), host.dp(12));
    parameters.setBackground(host.roundRect(host.SURFACE, 14, host.LINE, 1));
    TextView ph = host.text("模型选择", 16, host.INK);
    ph.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    parameters.addView(ph);
    EditText model =
        compactField(parameters, "文字模型", nonempty(row.optString("model"), preset.text), false);
    EditText visionField =
        compactField(
            parameters,
            "截图模型",
            row.optString("visionModel", row.optString("apiKey").isEmpty() ? "" : preset.vision),
            false);
    visionField.setHint("选填，留空关闭");
    model.setHint("选择或输入 ID");
    ModelChoices choices =
        new ModelChoices(
            host, dialog, selected, cache, endpoint, key, parameters, model, visionField, row);
    parameters.addView(host.text("截图模型留空时，不向该供应商发送截图。", 12, host.MUTED));
    LinearLayout advanced = host.vertical();
    TextView extra = host.text("高级设置  ›", 13, host.RED);
    extra.setGravity(Gravity.CENTER_VERTICAL);
    extra.setMinHeight(host.dp(44));
    extra.setOnClickListener(
        v -> {
          boolean open = advanced.getVisibility() != View.VISIBLE;
          advanced.setVisibility(open ? View.VISIBLE : View.GONE);
          extra.setText(open ? "收起设置  ∧" : "高级设置  ›");
        });
    parameters.addView(extra, host.matchWrap());
    parameters.addView(advanced, host.matchWrap());
    advanced.setVisibility(View.GONE);
    Switch enabled = new Switch(host);
    enabled.setText("启用此供应商");
    enabled.setTextColor(host.INK);
    enabled.setChecked(row.optString("apiKey").isEmpty() || row.optBoolean("enabled"));
    enabled.setMinHeight(host.dp(44));
    advanced.addView(enabled, host.matchWrap());
    Switch primary = new Switch(host);
    primary.setText("优先用于截图搜题");
    primary.setTextColor(host.INK);
    primary.setChecked(row.optBoolean("preferVision") && visionField.length() > 0);
    primary.setMinHeight(host.dp(44));
    advanced.addView(primary, host.matchWrap());
    TextView testStatus = host.text(lastTestState(row), 12, host.MUTED);
    advanced.addView(host.text("思考程度（仅支持该参数的 Chat Completions 模型）", 12, host.INK));
    Spinner reasoning = new Spinner(host);
    String[] levels = {"默认（由模型决定）", "低", "中", "高"};
    String[] values = {"", "low", "medium", "high"};
    reasoning.setAdapter(
        new ArrayAdapter<>(host, android.R.layout.simple_spinner_dropdown_item, levels));
    int selectedReasoning = 0;
    for (int i = 0; i < values.length; i++)
      if (values[i].equals(row.optString("reasoningEffort", ""))) selectedReasoning = i;
    reasoning.setSelection(selectedReasoning);
    advanced.addView(reasoning, host.matchWrap());
    final int[] previousReasoning = {selectedReasoning};
    reasoning.setOnItemSelectedListener(
        new android.widget.AdapterView.OnItemSelectedListener() {
          public void onNothingSelected(android.widget.AdapterView<?> parent) {}

          public void onItemSelected(
              android.widget.AdapterView<?> parent, View view, int position, long id) {
            if (position != previousReasoning[0]) {
              previousReasoning[0] = position;
              formDirty[0] = true;
              configStatus.setTextColor(host.ORANGE);
              configStatus.setText("当前有未保存修改");
              testStatus.setTextColor(host.MUTED);
              testStatus.setText("配置已修改，选择模型后保存");
            }
          }
        });
    advanced.addView(host.text("仅部分模型支持调整思考程度。", 12, host.MUTED));
    LinearLayout actions = host.vertical();
    actions.setPadding(host.dp(14), host.dp(6), host.dp(14), host.dp(6));
    actions.setBackground(host.roundRect(host.SURFACE, 0, host.LINE, 1));
    actions.addView(testStatus, host.matchWrap());
    LinearLayout actionButtons = host.horizontal();
    actions.addView(actionButtons, host.matchWrap());
    android.text.TextWatcher dirty =
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence x, int st, int count, int after) {}

          public void onTextChanged(CharSequence x, int st, int before, int count) {
            formDirty[0] = true;
            configStatus.setTextColor(host.ORANGE);
            configStatus.setText("当前有未保存修改");
            testStatus.setTextColor(host.MUTED);
            testStatus.setText("配置已修改，选择模型后保存");
          }

          public void afterTextChanged(android.text.Editable x) {}
        };
    visionField.addTextChangedListener(dirty);
    key.addTextChangedListener(dirty);
    endpoint.addTextChangedListener(dirty);
    model.addTextChangedListener(dirty);
    if (displayName != null) displayName.addTextChangedListener(dirty);
    Button test = host.transparentButton("测试连接", host.RED);
    actionButtons.addView(test, new LinearLayout.LayoutParams(0, host.dp(46), 1));
    test.setOnClickListener(
        v ->
            testConnection(
                dialog,
                test,
                testStatus,
                selected,
                row,
                key,
                endpoint,
                model,
                reasoning,
                configStatus,
                formDirty,
                selectedItem[0]));
    Button save = host.primaryButton(enabled.isChecked() ? "保存并启用" : "保存配置", 0xffc32d3c);
    enabled.setOnCheckedChangeListener(
        (button, checked) -> {
          save.setText(checked ? "保存并启用" : "保存配置");
          formDirty[0] = true;
        });
    primary.setOnCheckedChangeListener((button, checked) -> formDirty[0] = true);
    save.setOnClickListener(
        v -> {
          String url = providerUrl(endpoint.getText().toString()),
              token = key.getText().toString().trim(),
              m = model.getText().toString().trim();
          String label = custom ? displayName.getText().toString().trim() : preset.name;
          if (label.isEmpty()
              || url.isEmpty()
              || (enabled.isChecked() && (!token.matches("[!-~]+") || m.isEmpty()))) {
            host.toast(label.isEmpty() ? "请填写配置名称" : "请检查 HTTPS 地址、API Key 和文字模型");
            return;
          }
          if (enabled.isChecked() && choices.unsupportedImage()) {
            host.toast("此模型不支持识图，请更换截图模型或清空");
            return;
          }
          if (primary.isChecked()
              && enabled.isChecked()
              && visionField.getText().toString().trim().isEmpty()) {
            primary.setChecked(false);
          }
          if (choices.isTesting()) {
            host.toast("请等待本次识图验证结束");
            return;
          }
          try {
            boolean first = primary.isChecked() && enabled.isChecked();
            if (first)
              for (int i = 0; i < rows.length(); i++)
                if (rows.optJSONObject(i) != null) rows.getJSONObject(i).put("preferVision", false);
            row.put("id", selected)
                .put("name", label)
                .put("apiUrl", url)
                .put("apiKey", token)
                .put("model", m)
                .put("visionModel", visionField.getText().toString().trim())
                .put("reasoningEffort", values[reasoning.getSelectedItemPosition()])
                .put("directConfig", true)
                .put("preferVision", first)
                .put("enabled", enabled.isChecked());
            choices.saveChecks(row);
            if (saved == null && Providers.find(rows, selected) == null) rows.put(row);
            if (!host.store.saveModels(rows)) {
              host.toast("加密保存失败，原配置已保留，请检查设备密钥库");
              return;
            }
            host.resetConsent();
            host.getSharedPreferences("provider_ui", host.MODE_PRIVATE)
                .edit()
                .putString("last_provider", selected)
                .apply();
            host.refreshStatus();
            host.updateCaptureModes();
            int scrollY = scroll.getScrollY();
            dialog.dismiss();
            showModelManager(selected, scrollY);
            host.toast(enabled.isChecked() ? "配置已保存并启用" : "配置已保存，未启用");
          } catch (JSONException ex) {
            host.toast("保存失败");
          }
        });
    actionButtons.addView(save, new LinearLayout.LayoutParams(0, host.dp(46), 1));
    body.addView(parameters, host.margins(host.matchWrap(), 0, host.dp(12), 0, 0));
    if (saved != null && (custom || !row.optString("apiKey").isEmpty())) {
      Button remove = host.transparentButton("移除此配置和密钥", host.RED);
      remove.setOnClickListener(
          v ->
              new AlertDialog.Builder(host)
                  .setTitle("移除此配置？")
                  .setMessage("删除本机保存的密钥和参数，保留历史记录。")
                  .setNegativeButton("取消", null)
                  .setPositiveButton(
                      "移除",
                      (d, w) -> {
                        JSONArray keep = new JSONArray();
                        for (int i = 0; i < rows.length(); i++)
                          if (!selected.equals(rows.optJSONObject(i).optString("id")))
                            keep.put(rows.optJSONObject(i));
                        if (host.store.saveModels(keep)) {
                          host.resetConsent();
                          host.refreshStatus();
                          dialog.dismiss();
                        } else host.toast("无法保存更改");
                      })
                  .show());
      body.addView(remove, host.matchWrap());
    }
    shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    shell.addView(actions, host.matchWrap());
    dialog.setContentView(shell);
    dialog.setCanceledOnTouchOutside(false);
    dialog.setOnKeyListener(
        (d, k, event) -> {
          if (k == android.view.KeyEvent.KEYCODE_BACK
              && event.getAction() == android.view.KeyEvent.ACTION_UP) {
            confirmDiscard(formDirty[0], dialog::dismiss);
            return true;
          }
          return k == android.view.KeyEvent.KEYCODE_BACK;
        });
    dialog.show();
    Window window = dialog.getWindow();
    if (window != null) {
      window.setSoftInputMode(
          WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
              | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
      window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
      window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
      window.setStatusBarColor(host.BACKGROUND);
      window.setNavigationBarColor(host.BACKGROUND);
      window
          .getDecorView()
          .setSystemUiVisibility(
              host.dark
                  ? 0
                  : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                      | (Build.VERSION.SDK_INT >= 26
                          ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                          : 0));
      window.setBackgroundDrawableResource(android.R.color.transparent);
      window.setLayout(-1, -1);
    }
    scroll.post(
        () -> {
          if (previousScroll >= 0) scroll.scrollTo(0, previousScroll);
          else if (selectedItem[0] != null && selectedItem[0].getTop() > host.dp(240))
            scroll.scrollTo(0, Math.max(0, card.getTop() + selectedItem[0].getTop() - host.dp(65)));
        });
  }

  private int providerIcon(String id) {
    switch (id) {
      case "openai":
        return R.drawable.provider_openai;
      case "doubao":
        return R.drawable.provider_doubao;
      case "qwen":
        return R.drawable.provider_qwen;
      case "zhipu":
        return R.drawable.provider_zhipu;
      case "deepseek":
        return R.drawable.provider_deepseek;
      case "moonshot":
        return R.drawable.provider_kimi;
      case "siliconflow":
        return R.drawable.provider_siliconflow;
      case "hunyuan":
        return R.drawable.provider_hunyuan;
      default:
        return R.drawable.ui_layers;
    }
  }

  private View providerRow(
      String title, String status, int icon, boolean selected, Runnable action) {
    LinearLayout item = host.horizontal();
    item.setGravity(Gravity.CENTER_VERTICAL);
    item.setPadding(host.dp(8), host.dp(3), host.dp(8), host.dp(3));
    item.setMinimumHeight(host.dp(54));
    item.setBackground(
        host.roundRect(selected ? (host.dark ? 0xff462833 : 0xfffcf0f0) : Color.TRANSPARENT, 8));
    ImageView mark = host.iconImage(icon, Color.TRANSPARENT);
    mark.setPadding(host.dp(5), host.dp(5), host.dp(5), host.dp(5));
    item.addView(mark, new LinearLayout.LayoutParams(host.dp(40), host.dp(38)));
    LinearLayout copy = host.vertical();
    TextView name = host.text(title, 14, host.INK);
    name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    name.setSingleLine(true);
    name.setEllipsize(TextUtils.TruncateAt.END);
    copy.addView(name, host.matchWrap());
    TextView state = host.text(status, 11, host.MUTED);
    state.setTag("provider_state");
    state.setMaxLines(2);
    state.setEllipsize(TextUtils.TruncateAt.END);
    copy.addView(state, host.matchWrap());
    item.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
    TextView radio = host.centered(selected ? "◉" : "○", 21, selected ? host.RED : host.MUTED);
    item.addView(radio, new LinearLayout.LayoutParams(host.dp(32), host.dp(42)));
    item.setContentDescription(title + "，" + status + (selected ? "，当前编辑" : ""));
    item.setOnClickListener(v -> action.run());
    return item;
  }

  private void confirmDiscard(boolean dirty, Runnable action) {
    if (!dirty) {
      action.run();
      return;
    }
    new AlertDialog.Builder(host)
        .setTitle("配置尚未保存")
        .setMessage("切换或退出会丢失当前修改。请先保存，或确认放弃修改。")
        .setNegativeButton("继续编辑", null)
        .setPositiveButton("放弃修改", (d, w) -> action.run())
        .show();
  }

  private EditText compactField(LinearLayout parent, String label, String value, boolean secret) {
    LinearLayout line = host.horizontal();
    line.setGravity(Gravity.CENTER_VERTICAL);
    TextView caption = host.text(label, 12, host.INK);
    line.addView(caption, new LinearLayout.LayoutParams(host.dp(65), host.dp(40)));
    EditText input = host.input(label, secret);
    input.setSingleLine(true);
    input.setTextSize(12);
    input.setPadding(host.dp(10), 0, host.dp(10), 0);
    input.setBackground(host.roundRect(host.BACKGROUND, 8, host.LINE, 1));
    if (secret)
      input.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());
    input.setText(value);
    line.addView(input, new LinearLayout.LayoutParams(0, host.dp(36), 1));
    if (secret) {
      TextView eye = host.centered("◉", 18, host.MUTED);
      eye.setContentDescription("显示或隐藏 API Key");
      eye.setOnClickListener(
          v -> {
            boolean hidden = input.getTransformationMethod() != null;
            input.setTransformationMethod(
                hidden ? null : android.text.method.PasswordTransformationMethod.getInstance());
            input.setSelection(input.length());
          });
      line.addView(eye, new LinearLayout.LayoutParams(host.dp(32), host.dp(36)));
    }
    parent.addView(line, host.margins(host.matchWrap(), 0, host.dp(5), 0, 0));
    return input;
  }

  private String nonempty(String value, String fallback) {
    return value == null || value.trim().isEmpty() ? fallback : value;
  }

  private String configurationState(JSONObject row) {
    if (row == null || row.optString("apiKey").trim().isEmpty()) return "未配置";
    if (!row.optBoolean("enabled")) return "已保存 · 未启用";
    if (!AppStore.isModelReady(row)) return "配置不完整";
    return "配置完成 · 已启用" + (testMatches(row) ? " · 上次测试通过" : " · 连接未测试");
  }

  private boolean testMatches(JSONObject row) {
    if (row == null || row.optString("id").isEmpty()) return false;
    String tested =
        host.getSharedPreferences("provider_test", host.MODE_PRIVATE)
            .getString(row.optString("id"), "");
    return !tested.isEmpty() && tested.equals(configFingerprint(row));
  }

  private String configFingerprint(JSONObject row) {
    try {
      java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
      for (String key :
          new String[] {"id", "apiKey", "apiUrl", "model", "reasoningEffort", "directConfig"}) {
        byte[] b = row.optString(key).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        digest.update(java.nio.ByteBuffer.allocate(4).putInt(b.length).array());
        digest.update(b);
      }
      byte[] hash = digest.digest();
      StringBuilder out = new StringBuilder();
      for (byte b : hash) out.append(String.format(Locale.ROOT, "%02x", b & 255));
      return out.toString();
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private String lastTestState(JSONObject row) {
    if (row == null || row.optString("apiKey").isEmpty()) return "测试连接会请求文字模型，可能产生少量费用。";
    return testMatches(row) ? "配置成功：上次模型连接测试通过" : "已保存。测试文字模型可能产生少量费用。";
  }

  private void refreshProviderState(
      TextView configStatus, View selectedItem, JSONObject row, String id) {
    String state = configurationState(row);
    configStatus.setText(state);
    if (selectedItem != null) {
      TextView indicator = selectedItem.findViewWithTag("provider_state");
      if (indicator != null) indicator.setText(state);
      selectedItem.setContentDescription(
          nonempty(row.optString("name"), Providers.get(id).name) + "，" + state + "，当前编辑");
    }
  }

  private void testConnection(
      Dialog dialog,
      Button button,
      TextView status,
      String id,
      JSONObject original,
      EditText key,
      EditText endpoint,
      EditText model,
      Spinner reasoning,
      TextView configStatus,
      boolean[] dirty,
      View selectedItem) {
    String url = providerUrl(endpoint.getText().toString()),
        token = key.getText().toString().trim(),
        modelId = model.getText().toString().trim();
    if (url.isEmpty() || token.isEmpty() || modelId.isEmpty()) {
      status.setTextColor(host.RED);
      status.setText("请先填写有效的 HTTPS 地址、API Key 和模型 ID");
      return;
    }
    final JSONObject request;
    try {
      request =
          new JSONObject(original.toString())
              .put("id", id)
              .put("apiUrl", url)
              .put("apiKey", token)
              .put("model", modelId)
              .put("directConfig", true);
      if (reasoning != null)
        request.put(
            "reasoningEffort",
            new String[] {"", "low", "medium", "high"}[reasoning.getSelectedItemPosition()]);
    } catch (JSONException e) {
      status.setText("配置读取失败");
      return;
    }
    final String fingerprint = configFingerprint(request);
    button.setEnabled(false);
    status.setTextColor(host.MUTED);
    status.setText("正在测试连接…");
    host.executor.execute(
        () -> {
          com.xuebutong.app.net.ModelClient.Result response =
              new com.xuebutong.app.net.ModelClient().ask(request, "请只回复：连接成功", "");
          String result = response.text;
          host.runOnUiThread(
              () -> {
                if (!dialog.isShowing() || host.isFinishing()) return;
                button.setEnabled(true);
                if (!token.equals(key.getText().toString().trim())
                    || !url.equals(providerUrl(endpoint.getText().toString()))
                    || !modelId.equals(model.getText().toString().trim())
                    || (reasoning != null
                        && !request
                            .optString("reasoningEffort")
                            .equals(
                                new String[] {"", "low", "medium", "high"}
                                    [reasoning.getSelectedItemPosition()]))) {
                  status.setTextColor(host.MUTED);
                  status.setText("配置已更改，请重新测试");
                  return;
                }
                if (!response.ok) {
                  android.content.SharedPreferences tests =
                      host.getSharedPreferences("provider_test", host.MODE_PRIVATE);
                  if (fingerprint.equals(tests.getString(id, ""))) tests.edit().remove(id).apply();
                  if (configStatus != null && !dirty[0])
                    refreshProviderState(configStatus, selectedItem, original, id);
                  status.setTextColor(host.RED);
                  String safe = result == null ? "未收到有效回复" : result.replace(token, "[已隐藏]");
                  status.setText("连接测试失败：" + safe);
                } else {
                  host.getSharedPreferences("provider_test", host.MODE_PRIVATE)
                      .edit()
                      .putString(id, fingerprint)
                      .apply();
                  if (configStatus != null && !dirty[0])
                    refreshProviderState(configStatus, selectedItem, original, id);
                  status.setTextColor(host.GREEN);
                  status.setText((dirty == null || dirty[0]) ? "连接测试通过 · 请保存配置" : "配置成功 · 模型连接已验证");
                }
              });
        });
  }

  static String origin(String value) {
    try {
      java.net.URI uri = new java.net.URI(value.trim());
      if (!"https".equalsIgnoreCase(uri.getScheme())
          || uri.getHost() == null
          || uri.getUserInfo() != null) return "";
      return uri.getHost().toLowerCase(Locale.ROOT)
          + (uri.getPort() < 0 ? "" : ":" + uri.getPort());
    } catch (Exception e) {
      return "";
    }
  }

  private void guardEndpoint(EditText endpoint, EditText key, LinearLayout parent, String preset) {
    key.setSaveEnabled(false);
    if (Build.VERSION.SDK_INT >= 26) key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    TextView note = host.text("", 12, host.MUTED);
    parent.addView(note, host.matchWrap());
    final String[] previous = {origin(endpoint.getText().toString())};
    Runnable update =
        () -> {
          String domain = origin(endpoint.getText().toString());
          boolean changed = !domain.equals(previous[0]);
          if (changed) {
            key.setText("");
            key.setHint("请为新地址重新输入密钥");
            previous[0] = domain;
          }
          boolean official = !domain.isEmpty() && domain.equals(origin(preset));
          note.setTextColor(official ? host.MUTED : host.ORANGE);
          note.setText(
              domain.isEmpty()
                  ? "请先填写完整的 HTTPS 地址"
                  : (official ? "请求目标  " : "自定义地址，请核实后输入密钥  ") + domain);
        };
    endpoint.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence a, int b, int c, int d) {}

          public void onTextChanged(CharSequence a, int b, int c, int d) {
            update.run();
          }

          public void afterTextChanged(android.text.Editable e) {}
        });
    update.run();
  }

  private String providerUrl(String entry) {
    return ModelDiscoveryClient.chatUrl(entry);
  }
}
