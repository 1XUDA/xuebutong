package com.xuebutong.app.overlay;

/** 窗口的持久位置与临时避让位置分开。 */
final class WindowState {
  private int normalY;
  private boolean adjusted;
  private int bottom;
  private int repairs;
  private long first;

  // 旋转、分屏缩放后不能再套用上一个屏幕高度下保存的临时坐标。
  void resetInsets() {
    adjusted = false;
    bottom = 0;
  }

  static int within(int coordinate, int extent, int size, int start, int end) {
    return Math.max(start, Math.min(coordinate, extent - Math.max(1, size) - end));
  }

  static boolean canCheck(
      boolean running, boolean enhanced, boolean paused, boolean attached, boolean visible) {
    return running && enhanced && !paused && attached && visible;
  }

  int fit(int y, int height, int available, int edge, boolean keyboard) {
    if (!adjusted) normalY = y;
    adjusted = keyboard;
    bottom = available;
    return keyboard ? Math.min(normalY, Math.max(edge, bottom - height - edge)) : normalY;
  }

  int preferred(int current) {
    return adjusted ? normalY : current;
  }

  int drag(int y, int height, int edge) {
    normalY = adjusted ? Math.min(y, Math.max(edge, bottom - height - edge)) : y;
    return normalY;
  }

  boolean canRepair(
      boolean running, boolean permitted, boolean attached, boolean paused, long now) {
    if (!running || !permitted || attached || paused) return false;
    if (repairs == 0 || now - first >= 60000) {
      repairs = 0;
      first = now;
    }
    if (repairs >= 2) return false;
    repairs++;
    return true;
  }
}
