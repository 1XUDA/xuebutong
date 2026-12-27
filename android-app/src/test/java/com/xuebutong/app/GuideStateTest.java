package com.xuebutong.app;

import static org.junit.Assert.*;
import org.junit.Test;

public final class GuideStateTest {
  @Test public void permissionsBeforeActivation() {
    GuideState s=new GuideState(false,false,false,true,false,false,true);
    assertEquals("待授权",s.badge());
    assertEquals(GuideState.Action.OVERLAY,s.action());
  }
  @Test public void enabledButNotConnected() {
    GuideState s=new GuideState(true,true,false,true,false,false,true);
    assertEquals("等待连接",s.badge());
    assertEquals(GuideState.Action.ACCESS,s.action());
    assertEquals("去开启",new GuideState(true,false,false,true,false,false,true).accessStatus());
  }
  @Test public void readyBeforeRunning() {
    GuideState s=new GuideState(true,true,true,true,false,false,true);
    assertEquals("已就绪",s.badge());
    assertEquals(GuideState.Action.START,s.action());
    s=new GuideState(true,true,true,true,true,false,true);
    assertEquals("增强运行中",s.badge());
    assertEquals(GuideState.Action.LOCATE,s.action());
    assertEquals("普通模式",new GuideState(true,true,true,false,true,false,true).badge());
  }
  @Test public void screenshotDoesNotRequireAccessibility() {
    GuideState s=new GuideState(true,false,false,true,false,true,true);
    assertEquals(GuideState.Action.START,s.action());
    assertEquals("启动截图搜题",s.label());
  }
  @Test public void enhancedHostDoesNotNeedOverlayPermission() {
    GuideState s=new GuideState(false,true,true,true,false,false,true);
    assertTrue(s.enhancedActive());
    assertTrue(s.canShow());
    assertEquals("已就绪",s.badge());
    assertEquals(GuideState.Action.START,s.action());
    assertEquals("启动悬浮窗搜题",s.label());
    s=new GuideState(false,true,true,true,true,false,true);
    assertEquals("增强运行中",s.badge());
    assertEquals(GuideState.Action.LOCATE,s.action());
  }
  @Test public void oldSystemFallsBackToOverlayPermission() {
    GuideState s=new GuideState(false,true,true,true,false,false,false);
    assertFalse(s.enhancedActive());
    assertFalse(s.canShow());
    assertEquals("待授权",s.badge());
    assertEquals(GuideState.Action.OVERLAY,s.action());
  }
}
