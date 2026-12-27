package com.xuebutong.app.qa;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.util.Log;
import com.xuebutong.app.screen.LocalOcr;

/** 仅 debug 使用：对指定图片运行本地 OCR 并写入 logcat，供离线核对识字质量。 */
public final class OcrProbe extends Activity {
  @Override
  protected void onCreate(Bundle b) {
    super.onCreate(b);
    final String path = getIntent().getStringExtra("path");
    new Thread(
            () -> {
              try {
                Bitmap image = BitmapFactory.decodeFile(path);
                String text = image == null ? "" : new LocalOcr(this).read(image);
                Log.d("XBT_OCR_PROBE", "OCR>>>\n" + text + "\n<<<OCR");
              } catch (Throwable error) {
                Log.e("XBT_OCR_PROBE", "FAIL", error);
              }
            })
        .start();
  }
}
