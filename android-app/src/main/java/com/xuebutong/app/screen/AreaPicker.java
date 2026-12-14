package com.xuebutong.app.screen;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.function.Consumer;

/** 屏幕坐标转换成比例，选区完成后先移除遮罩，再取图。 */
public final class AreaPicker extends View {
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF region = new RectF();
  private final Consumer<RectF> done;
  private final float dp = getResources().getDisplayMetrics().density;
  private float x, y;

  public AreaPicker(Context context, Consumer<RectF> done) {
    super(context);
    this.done = done;
    setContentDescription("拖动框选题目，轻触取消");
  }

  @Override
  protected void onDraw(Canvas c) {
    c.save();
    c.clipRect(region, Region.Op.DIFFERENCE);
    c.drawColor(0x88191a26);
    c.restore();
    paint.setColor(0xffffffff);
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(2 * dp);
    c.drawRect(region, paint);
    paint.setStyle(Paint.Style.FILL);
    paint.setTextAlign(Paint.Align.CENTER);
    paint.setTextSize(15 * dp);
    if (region.isEmpty()) c.drawText("拖动框选题目，轻触取消", getWidth() / 2f, getHeight() / 2f, paint);
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        x = e.getX();
        y = e.getY();
        break;
      case MotionEvent.ACTION_MOVE:
      case MotionEvent.ACTION_UP:
        region.set(x, y, e.getX(), e.getY());
        region.sort();
        invalidate();
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
          if (region.width() < 48 * dp || region.height() < 34 * dp) done.accept(null);
          else {
            int[] offset = new int[2];
            getLocationOnScreen(offset);
            android.util.DisplayMetrics metrics = new android.util.DisplayMetrics();
            getDisplay().getRealMetrics(metrics);
            float w = metrics.widthPixels, h = metrics.heightPixels;
            done.accept(
                new RectF(
                    (region.left + offset[0]) / w,
                    (region.top + offset[1]) / h,
                    (region.right + offset[0]) / w,
                    (region.bottom + offset[1]) / h));
          }
        }
        break;
      case MotionEvent.ACTION_CANCEL:
        done.accept(null);
        break;
    }
    return true;
  }
}
