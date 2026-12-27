package com.xuebutong.app.qa;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.widget.TextView;

/** 仅 debug 使用的复现页：调用 setHideOverlayWindows(true) 验证无障碍悬浮窗不被隐藏。 */
public final class HideProbe extends Activity {
  @Override
  protected void onCreate(Bundle b) {
    super.onCreate(b);
    if (getIntent().getBooleanExtra("overlay", false)) {
      android.content.Intent overlay =
          new android.content.Intent(this, com.xuebutong.app.overlay.OverlayService.class);
      if (Build.VERSION.SDK_INT >= 26) startForegroundService(overlay);
      else startService(overlay);
    }
    if (Build.VERSION.SDK_INT >= 31 && getIntent().getBooleanExtra("hide", true))
      getWindow().setHideOverlayWindows(true);
    TextView text = new TextView(this);
    text.setPadding(48, 160, 48, 24);
    text.setTextSize(25);
    text.setText(
        "隐藏普通悬浮窗测试页\nsetHideOverlayWindows(true)\n\n若增强模式正常，应仍能看到无障碍悬浮球。");
    setContentView(text);
  }
}
