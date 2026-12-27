package com.xuebutong.app.overlay;

import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.view.WindowManager;

/** 悬浮窗宿主：普通应用悬浮窗或无障碍悬浮窗。窗口类型和上下文由宿主决定。 */
public final class OverlayHost {
  private final Context context;
  private final WindowManager manager;
  private final int type;
  private final String label;
  private final boolean accessibility;

  private OverlayHost(Context context, int type, String label, boolean accessibility) {
    this.context = context;
    this.manager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
    this.type = type;
    this.label = label;
    this.accessibility = accessibility;
  }

  public static OverlayHost legacy(Context context) {
    return new OverlayHost(
        context,
        Build.VERSION.SDK_INT >= 26
            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            : WindowManager.LayoutParams.TYPE_PHONE,
        "应用悬浮窗",
        false);
  }

  // 必须传入无障碍服务的窗口上下文，token 才会由无障碍连接下发。
  public static OverlayHost accessibility(Context visualContext) {
    return new OverlayHost(
        visualContext, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, "无障碍悬浮窗", true);
  }

  public boolean isAccessibility() {
    return accessibility;
  }

  public String label() {
    return label;
  }

  public String typeName() {
    if (type == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
      return "TYPE_ACCESSIBILITY_OVERLAY";
    if (type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
      return "TYPE_APPLICATION_OVERLAY";
    return "TYPE_PHONE";
  }

  public int windowType() {
    return type;
  }

  public Context context() {
    return context;
  }

  public WindowManager windowManager() {
    return manager;
  }

  // API 30+ 读取当前窗口边界与系统栏/刘海安全区；旧系统返回 false，调用方回退 DisplayMetrics。
  public boolean safeArea(Rect bounds, int[] insets) {
    if (Build.VERSION.SDK_INT < 30 || manager == null) return false;
    try {
      android.view.WindowMetrics metrics = manager.getCurrentWindowMetrics();
      bounds.set(metrics.getBounds());
      android.graphics.Insets safe =
          metrics
              .getWindowInsets()
              .getInsetsIgnoringVisibility(
                  android.view.WindowInsets.Type.systemBars()
                      | android.view.WindowInsets.Type.displayCutout());
      insets[0] = safe.top;
      insets[1] = safe.left;
      insets[2] = safe.right;
      insets[3] = safe.bottom;
      return true;
    } catch (RuntimeException unavailable) {
      return false;
    }
  }

  // API 30+ 读取显示高度与输入法底部 Insets；out[0]=ime 高度，out[1]=是否可见。
  public boolean imeArea(Rect bounds, int[] out) {
    if (Build.VERSION.SDK_INT < 30 || manager == null) return false;
    try {
      android.view.WindowMetrics metrics = manager.getCurrentWindowMetrics();
      bounds.set(metrics.getBounds());
      android.view.WindowInsets wi = metrics.getWindowInsets();
      int ime = android.view.WindowInsets.Type.ime();
      out[0] = wi.getInsets(ime).bottom;
      out[1] = wi.isVisible(ime) ? 1 : 0;
      return true;
    } catch (RuntimeException unavailable) {
      return false;
    }
  }
}
