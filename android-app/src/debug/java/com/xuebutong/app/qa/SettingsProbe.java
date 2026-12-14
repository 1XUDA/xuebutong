package com.xuebutong.app.qa;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

public final class SettingsProbe extends Activity {
  protected void onCreate(Bundle b) {
    super.onCreate(b);
    TextView text = new TextView(this);
    text.setPadding(48, 160, 48, 24);
    text.setTextSize(25);
    text.setText("地球围绕什么运行？\nA. 太阳\nB. 月球\nC. 火星\nD. 木星");
    if (getIntent().getBooleanExtra("fullpage", false))
      text.setText("返回\n第 1 章 课堂练习\n1 / 10\n单选题（2.0分）\n地球围绕什么运行？\nA\n太阳\nB\n月球\nC\n火星\nD\n木星\n下一题");
    if (getIntent().getBooleanExtra("dynamic", false)) {
      text.setTextSize(21);
      text.setOnClickListener(v -> text.setSelected(!text.isSelected()));
      text.post(
          new Runnable() {
            int tick;

            public void run() {
              if (isFinishing() || isDestroyed()) return;
              String stem = text.isSelected() ? "月球围绕什么运行？" : "地球围绕什么运行？";
              text.setText(
                  "返回\n第 1 章 课堂练习\n学习进度更新 "
                      + (++tick)
                      + "\n单选题（2.0分）\n"
                      + stem
                      + "\nA\n太阳\nB\n月球\nC\n火星\nD\n木星\n下一题");
              text.postDelayed(this, 270);
            }
          });
    }
    if ("multi".equals(getIntent().getStringExtra("sample"))) {
      text.setText("多选题\n以下哪些是行星？\nA. 地球\nB. 太阳\nC. 火星\nD. 月球");
    }
    if ("long".equals(getIntent().getStringExtra("sample"))) {
      text.setText("请按顺序列出示例中的所有步骤。");
    }
    setContentView(text);
    if (getIntent().getBooleanExtra("netqa", false))
      new Thread(
              () -> {
                try {
                  com.xuebutong.app.net.MockChecks.run(this);
                } catch (Throwable t) {
                  android.util.Log.e("V7QA", "FAIL", t);
                }
              })
          .start();
    if (getIntent().getBooleanExtra("qa", false))
      new Thread(
              () -> {
                try {
                  com.xuebutong.app.bank.DeviceChecks.run(this);
                } catch (Throwable t) {
                  android.util.Log.e("V7QA", "FAIL", t);
                }
              })
          .start();
  }
}
