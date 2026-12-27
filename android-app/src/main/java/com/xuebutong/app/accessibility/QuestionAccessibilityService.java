package com.xuebutong.app.accessibility;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import com.xuebutong.app.data.AppStore;
import com.xuebutong.app.overlay.OverlayHost;
import com.xuebutong.app.overlay.OverlayService;

public final class QuestionAccessibilityService extends AccessibilityService {
  private static volatile QuestionAccessibilityService connectedService;
  private volatile OverlayHost overlayHost;

  public static boolean isConnected() {
    return connectedService != null;
  }

  /** 增强模式的无障碍悬浮窗宿主；未连接或 Android 8.0 以下返回 null。 */
  public static OverlayHost overlayHost() {
    QuestionAccessibilityService service = connectedService;
    return service == null ? null : service.overlayHost;
  }

  public static PageText capturePage() {
    return PageText.read(connectedService);
  }

  /**
   * 通过无障碍服务截取整屏，不占用 MediaProjection，避免与学习通自身屏幕采集冲突。
   * 仅 Android 11+ 可用。
   */
  @android.annotation.TargetApi(Build.VERSION_CODES.R)
  public static android.graphics.Bitmap screenshot() throws InterruptedException {
    final QuestionAccessibilityService service = connectedService;
    if (service == null) throw new IllegalStateException("无障碍服务未连接，请重新开启");
    if (Build.VERSION.SDK_INT < 30) throw new IllegalStateException("当前系统不支持无障碍截图");
    final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
    final android.graphics.Bitmap[] result = new android.graphics.Bitmap[1];
    final String[] failure = new String[1];
    service.takeScreenshot(
        android.view.Display.DEFAULT_DISPLAY,
        service.getMainExecutor(),
        new AccessibilityService.TakeScreenshotCallback() {
          @Override
          public void onSuccess(AccessibilityService.ScreenshotResult screenshot) {
            android.hardware.HardwareBuffer buffer = screenshot.getHardwareBuffer();
            try {
              android.graphics.Bitmap hardware =
                  android.graphics.Bitmap.wrapHardwareBuffer(buffer, screenshot.getColorSpace());
              if (hardware != null)
                result[0] = hardware.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
            } finally {
              buffer.close();
            }
            latch.countDown();
          }

          @Override
          public void onFailure(int errorCode) {
            failure[0] = "无障碍截图失败（错误码 " + errorCode + "）";
            latch.countDown();
          }
        });
    if (!latch.await(8, java.util.concurrent.TimeUnit.SECONDS))
      throw new IllegalStateException("截取屏幕超时，请重试");
    if (result[0] == null)
      throw new IllegalStateException(failure[0] != null ? failure[0] : "截取屏幕失败，请重试");
    return result[0];
  }

  public static boolean isEnabled(Context context) {
    String enabled =
        Settings.Secure.getString(
            context.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
    if (enabled == null) {
      return false;
    }
    ComponentName component = new ComponentName(context, QuestionAccessibilityService.class);
    for (String entry : enabled.split(":")) {
      if (component.equals(ComponentName.unflattenFromString(entry))) return true;
    }
    return false;
  }

  @Override
  protected void onServiceConnected() {
    super.onServiceConnected();
    connectedService = this;
    prepareOverlayHost();
    OverlayService.onAccessibilityChanged();
    resumeOverlayIfNeeded();
  }

  // TYPE_ACCESSIBILITY_OVERLAY 的 token 由无障碍连接下发，必须使用无障碍窗口上下文。
  private void prepareOverlayHost() {
    overlayHost = null;
    if (Build.VERSION.SDK_INT < 26) return;
    Context visual = this;
    if (Build.VERSION.SDK_INT >= 30) {
      try {
        Context windowContext =
            createWindowContext(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, null);
        if (windowContext != null) visual = windowContext;
      } catch (RuntimeException unavailable) {
        // 个别系统不允许从无障碍服务创建窗口上下文，退回无障碍服务自身上下文。
      }
    }
    try {
      OverlayHost candidate = OverlayHost.accessibility(visual);
      if (candidate.windowManager() != null) overlayHost = candidate;
    } catch (RuntimeException unavailable) {
      overlayHost = null;
    }
  }

  // 进程被系统回收后无障碍服务会被重新绑定；用户未停止搜题时尝试恢复前台服务。
  private void resumeOverlayIfNeeded() {
    if (overlayHost == null || OverlayService.isRunning()) return;
    AppStore store = new AppStore(this);
    if (!store.boolSetting("overlay_repair", true) || !store.boolSetting("overlay_active", false))
      return;
    try {
      Intent start = new Intent(this, OverlayService.class);
      if (Build.VERSION.SDK_INT >= 26) startForegroundService(start);
      else startService(start);
    } catch (RuntimeException blocked) {
      store.set("host_notice", "系统限制后台恢复，请打开学不通重新启动搜题");
    }
  }

  @Override
  public void onAccessibilityEvent(AccessibilityEvent event) {
    // 只检查事件类型，不读取事件文本、来源应用或窗口内容。
    if (event == null) return;
    int type = event.getEventType();
    if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        || type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
      OverlayService.onWindowChanged();
    }
  }

  @Override
  public void onInterrupt() {}

  @Override
  public boolean onUnbind(Intent intent) {
    clearOverlayHost();
    clearConnectedService();
    return super.onUnbind(intent);
  }

  @Override
  public void onDestroy() {
    clearOverlayHost();
    clearConnectedService();
    super.onDestroy();
  }

  private void clearOverlayHost() {
    overlayHost = null;
    OverlayService.onAccessibilityChanged();
  }

  private void clearConnectedService() {
    if (connectedService == this) {
      connectedService = null;
    }
  }
}
