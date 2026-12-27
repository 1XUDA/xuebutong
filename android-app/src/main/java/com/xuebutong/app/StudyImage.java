package com.xuebutong.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import com.xuebutong.app.screen.LocalOcr;
import java.io.*;

/** 对用户从文档选择器授权的单张图片做本地文字识别。不保存 URI 或图片。 */
final class StudyImage {
  private static final int MAX_BYTES = 12 * 1024 * 1024;

  static int sample(int width, int height) {
    if (width <= 0 || height <= 0 || Math.max(width, height) > 32000)
      throw new IllegalArgumentException("请换一张图片，或先裁剪到一道题");
    int scale = 1;
    while (Math.max(width, height) / scale > 2304
        || (long) width * height / scale / scale > 3400000) scale *= 2;
    return scale;
  }

  static String recognize(Context context, Uri uri) throws IOException {
    if (!"content".equals(uri.getScheme())) throw new IOException();
    byte[] data;
    try (InputStream in = context.getContentResolver().openInputStream(uri);
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      if (in == null) throw new IOException();
      byte[] buf = new byte[32768];
      int n;
      while ((n = in.read(buf)) != -1) {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
        if (out.size() + n > MAX_BYTES) throw new IllegalArgumentException("图片超过 12 MB，请裁剪后重试");
        out.write(buf, 0, n);
      }
      data = out.toByteArray();
    }
    Bitmap bitmap = decode(data);
    if (bitmap == null) throw new IOException();
    try (LocalOcr ocr = new LocalOcr(context)) {
      return ocr.read(bitmap).trim();
    } finally {
      bitmap.recycle();
    }
  }

  private static Bitmap decode(byte[] data) throws IOException {
    if (Build.VERSION.SDK_INT >= 28) {
      return ImageDecoder.decodeBitmap(
          ImageDecoder.createSource(java.nio.ByteBuffer.wrap(data)),
          (decoder, info, source) -> {
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setTargetSampleSize(
                sample(info.getSize().getWidth(), info.getSize().getHeight()));
          });
    }
    BitmapFactory.Options opts = new BitmapFactory.Options();
    opts.inJustDecodeBounds = true;
    BitmapFactory.decodeByteArray(data, 0, data.length, opts);
    opts.inSampleSize = sample(opts.outWidth, opts.outHeight);
    opts.inJustDecodeBounds = false;
    Bitmap src = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
    if (src == null) throw new IOException();
    int orientation;
    try {
      orientation =
          new ExifInterface(new ByteArrayInputStream(data))
              .getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
    } catch (IOException e) {
      return src;
    }
    Matrix matrix = new Matrix();
    switch (orientation) {
      case 2:
        matrix.setScale(-1, 1);
        break;
      case 3:
        matrix.setRotate(180);
        break;
      case 4:
        matrix.setScale(1, -1);
        break;
      case 5:
        matrix.setRotate(90);
        matrix.postScale(-1, 1);
        break;
      case 6:
        matrix.setRotate(90);
        break;
      case 7:
        matrix.setRotate(-90);
        matrix.postScale(-1, 1);
        break;
      case 8:
        matrix.setRotate(-90);
        break;
      default:
        return src;
    }
    Bitmap rotated = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), matrix, true);
    if (rotated != src) src.recycle();
    return rotated;
  }
}
