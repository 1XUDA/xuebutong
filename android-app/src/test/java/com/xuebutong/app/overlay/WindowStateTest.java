package com.xuebutong.app.overlay;

import static org.junit.Assert.*;
import org.junit.Test;

public final class WindowStateTest {
  @Test public void temporarilyHiddenIsNotADetach() {
    WindowState state = new WindowState();
    assertFalse(WindowState.canCheck(true, true, false, true, false));
    assertFalse(state.canRepair(true, true, true, false, 5));
    assertTrue(WindowState.canCheck(true, true, false, true, true));
    assertFalse(state.canRepair(true, true, true, false, 6));
  }

  @Test public void onlyReflowVisibleAndActive() {
    assertFalse(WindowState.canCheck(false, true, false, true, true));
    assertFalse(WindowState.canCheck(true, false, false, true, true));
    assertFalse(WindowState.canCheck(true, true, true, true, true));
    assertFalse(WindowState.canCheck(true, true, false, false, true));
  }

  @Test public void actualDetachRespectsConsentAndLimit() {
    WindowState state = new WindowState();
    assertFalse(state.canRepair(false, true, false, false, 1));
    assertFalse(state.canRepair(true, false, false, false, 2));
    assertFalse(state.canRepair(true, true, false, true, 3));
    assertTrue(state.canRepair(true, true, false, false, 4));
    assertTrue(state.canRepair(true, true, false, false, 10));
    assertFalse(state.canRepair(true, true, false, false, 59999));
    assertTrue(state.canRepair(true, true, false, false, 60004));
  }

  @Test public void avoidCutoutsAndEdges() {
    assertEquals(95,WindowState.within(-400,1920,55,95,40));
    assertEquals(1825,WindowState.within(2000,1920,55,95,40));
    assertEquals(752,WindowState.within(752,1920,55,95,40));
    assertEquals(8,WindowState.within(8,3,10,8,8));
  }

  @Test public void restoreKeyboardAndDiscardOldScreenAfterRotation() {
    WindowState state = new WindowState();
    assertEquals(712,state.fit(1640,80,800,8,true));
    assertEquals(1640,state.preferred(712));
    assertEquals(1640,state.fit(712,80,2000,8,false));
    state.fit(1640,80,800,8,true);
    state.resetInsets();
    assertEquals(591,state.fit(591,80,775,8,false));
  }

  @Test public void manualDragReplacesTemporaryKeyboardPosition() {
    WindowState state=new WindowState();
    state.fit(1640,80,800,8,true);
    assertEquals(148,state.drag(148,80,8));
    assertEquals(148,state.fit(148,80,2000,8,false));
  }
}
