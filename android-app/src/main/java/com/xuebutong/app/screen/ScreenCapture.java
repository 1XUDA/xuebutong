package com.xuebutong.app.screen;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import java.nio.ByteBuffer;

/** 授权仅在当前服务生命周期内有效。采集后立即断开输出表面。 */
public final class ScreenCapture {
  private final Context context;
  private final Runnable onRevoked;
  private MediaProjection projection;
  private VirtualDisplay display;
  private final Handler main = new Handler(Looper.getMainLooper());

  public ScreenCapture(Context context, Runnable onRevoked) {
    this.context = context;
    this.onRevoked = onRevoked;
  }

  public synchronized void start(Intent data) {
    stop();
    MediaProjection p =
        context
            .getSystemService(MediaProjectionManager.class)
            .getMediaProjection(Activity.RESULT_OK, data);
    if (p == null) throw new IllegalStateException("未取得屏幕共享授权");
    projection = p;
    p.registerCallback(
        new MediaProjection.Callback() {
          @Override
          public void onStop() {
            synchronized (ScreenCapture.this) {
              if (projection != p) return;
              projection = null;
              if (display != null) {
                display.release();
                display = null;
              }
            }
            onRevoked.run();
          }
        },
        main);
  }

  public synchronized void stop() {
    MediaProjection p = projection;
    projection = null;
    if (display != null) {
      display.release();
      display = null;
    }
    if (p != null) p.stop();
  }

  public DisplayMetrics metrics() {
    DisplayMetrics m = new DisplayMetrics();
    context.getSystemService(WindowManager.class).getDefaultDisplay().getRealMetrics(m);
    return m;
  }

  public synchronized Bitmap capture(android.graphics.RectF area) throws InterruptedException {
    if (projection == null) throw new IllegalStateException("屏幕共享已结束，请回到 App 重新启动搜题");
    DisplayMetrics m = metrics();
    // 某些设备首次连接静止页面时没有首帧。只重连一次读取表面，复用同一个授权和虚拟显示。
    Bitmap frame = readFrame(m, area, 900);
    if (frame != null) return frame;
    Thread.sleep(50);
    DisplayMetrics current = metrics();
    if (m.widthPixels != current.widthPixels || m.heightPixels != current.heightPixels)
      throw new IllegalStateException("屏幕方向已改变，请重新框选");
    frame = readFrame(current, area, 1450);
    if (frame != null) return frame;
    throw new IllegalStateException("未获取到可读画面，请检查共享授权后重试");
  }

  private Bitmap readFrame(DisplayMetrics m, android.graphics.RectF area, int timeout)
      throws InterruptedException {
    try (ImageReader reader =
        ImageReader.newInstance(m.widthPixels, m.heightPixels, PixelFormat.RGBA_8888, 2)) {
      if (display == null) {
        display =
            projection.createVirtualDisplay(
                "学不通 · 截图搜题",
                m.widthPixels,
                m.heightPixels,
                m.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.getSurface(),
                null,
                main);
      } else {
        display.resize(m.widthPixels, m.heightPixels, m.densityDpi);
        display.setSurface(reader.getSurface());
      }
      long deadline = SystemClock.elapsedRealtime() + timeout;
      try {
        while (SystemClock.elapsedRealtime() < deadline) {
          try (Image image = reader.acquireLatestImage()) {
            if (image != null) {
              Image.Plane plane = image.getPlanes()[0];
              ByteBuffer data = plane.getBuffer();
              int width = image.getWidth(), height = image.getHeight();
              int x = Math.max(0, (int) Math.ceil(area.left * width - 0.001)),
                  y = Math.max(0, (int) Math.ceil(area.top * height - 0.001));
              int cw = Math.min(width, (int) Math.floor(area.right * width + 0.001)) - x;
              int ch = Math.min(height, (int) Math.floor(area.bottom * height + 0.001)) - y;
              if (cw < 2 || ch < 2) throw new IllegalStateException("选区无效，请重新框选");
              // 只复制选中区域。RGBA_8888 在 Android 位图原生缓冲区中可直接按行读取。
              Bitmap frame = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888);
              int stride = plane.getRowStride(), pixel = plane.getPixelStride();
              if (pixel == 4 && stride == cw * 4 && x == 0) {
                data.position(y * stride);
                frame.copyPixelsFromBuffer(data);
              } else {
                int[] row = new int[cw];
                byte[] bytes = new byte[(cw - 1) * pixel + 3];
                for (int r = 0; r < ch; r++) {
                  data.position((r + y) * stride + x * pixel);
                  data.get(bytes);
                  for (int col = 0, k = 0; col < cw; col++, k += pixel)
                    row[col] =
                        0xff000000
                            | ((bytes[k] & 255) << 16)
                            | ((bytes[k + 1] & 255) << 8)
                            | (bytes[k + 2] & 255);
                  frame.setPixels(row, 0, cw, 0, r, cw, 1);
                }
              }
              return frame;
            }
          }
          Thread.sleep(35);
        }
      } finally {
        display.setSurface(null);
      }
    }
    return null;
  }
}
