package com.xuebutong.app;

/** 开关表示意愿。系统权限、连接状态与服务运行状态各自独立。 */
final class GuideState {
  enum Action {
    OVERLAY,
    ACCESS,
    START,
    LOCATE
  }

  final boolean allowed, enabled, connected, enhanced, running, shot, supported;

  GuideState(
      boolean allowed,
      boolean enabled,
      boolean connected,
      boolean enhanced,
      boolean running,
      boolean shot,
      boolean supported) {
    this.allowed = allowed;
    this.enabled = enabled;
    this.connected = connected;
    this.enhanced = enhanced;
    this.running = running;
    this.shot = shot;
    this.supported = supported;
  }

  /** 增强模式生效：系统支持无障碍悬浮窗、开关开启且无障碍已连接。 */
  boolean enhancedActive() {
    return supported && enhanced && connected;
  }

  /** 增强模式连上无障碍后由无障碍悬浮窗显示，不再依赖悬浮窗权限。 */
  boolean canShow() {
    return allowed || enhancedActive();
  }

  String badge() {
    if (!canShow()) return "待授权";
    if (!supported || !enhanced) return "普通模式";
    if (!connected) return enabled ? "等待连接" : "待配置";
    return running ? "增强运行中" : "已就绪";
  }

  String accessStatus() {
    return connected ? "已连接" : enabled ? "等待连接" : "去开启";
  }

  Action action() {
    if (enhancedActive()) return running ? Action.LOCATE : Action.START;
    if (!canShow()) return Action.OVERLAY;
    if (!shot && !connected) return Action.ACCESS;
    return running ? Action.LOCATE : Action.START;
  }

  String label() {
    switch (action()) {
      case OVERLAY:
        return "允许显示悬浮窗";
      case ACCESS:
        return enabled ? "检查无障碍连接" : "前往无障碍设置";
      case START:
        return shot ? "启动截图搜题" : "启动悬浮窗搜题";
      default:
        return "找回悬浮球";
    }
  }
}
