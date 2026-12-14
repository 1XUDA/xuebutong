package com.xuebutong.app.net;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import com.xuebutong.app.net.ModelDiscoveryClient.Vision;
import java.security.SecureRandom;
import java.util.Locale;
import org.json.JSONObject;

/** 只由用户点击验证触发，不申请屏幕权限，不读取本机图片。 */
public final class VisionProbe {
  private static final String LABELS = "红绿蓝黄黑紫";
  private static final int[] COLORS = {
    0xffef1520, 0xff00b338, 0xff005cff, 0xffffdd00, 0xff080808, 0xff9322c5
  };
  private final ModelClient client = new ModelClient();

  public void cancel() {
    client.cancel();
  }

  public static final class Outcome {
    public final Vision vision;
    public final String message;

    Outcome(Vision vision, String message) {
      this.vision = vision;
      this.message = message;
    }
  }

  public Outcome run(JSONObject config) {
    Bitmap image = Bitmap.createBitmap(520, 120, Bitmap.Config.ARGB_8888);
    try {
      Canvas canvas = new Canvas(image);
      canvas.drawColor(0xffffffff);
      Paint paint = new Paint();
      SecureRandom random = new SecureRandom();
      StringBuilder answer = new StringBuilder();
      for (int i = 0; i < 5; i++) {
        int color = random.nextInt(COLORS.length);
        answer.append(LABELS.charAt(color));
        paint.setColor(COLORS[color]);
        canvas.drawRect(16 + 100 * i, 16, 104 + 100 * i, 104, paint);
      }
      ModelClient.Result reply =
          client.probe(
              config, "读图。请从左到右依次给出图片中五个色块的颜色，颜色可重复，每个色块从红、绿、蓝、黄、黑、紫中选一个字。只输出五个汉字，不加标点。", image);
      if (reply.imageUnsupported) return new Outcome(Vision.NO, "接口明确拒绝了该模型的图片输入");
      if (!reply.ok) return new Outcome(Vision.UNKNOWN, reply.text);
      if (matches(reply.text, answer.toString())) return new Outcome(Vision.VERIFIED, "已正确识别随机测试图");
      return new Outcome(Vision.UNKNOWN, "未正确识别色块，暂时无法确认识图能力");
    } catch (RuntimeException ex) {
      return new Outcome(Vision.UNKNOWN, "验证未完成，可稍后重试");
    } finally {
      image.recycle();
    }
  }

  static boolean matches(String reply, String answer) {
    return reply != null
        && answer.length() == 5
        && answer.equals(reply.replaceAll("[\\s,，。、;；|\\-]+", ""));
  }

  static boolean rejected(String error) {
    if (error == null) return false;
    String s = error.toLowerCase(Locale.ROOT);
    for (String marker :
        new String[] {
          "does not support image",
          "doesn't support image",
          "does not support vision",
          "model does not support input_image",
          "image input is not supported",
          "image inputs are not supported",
          "images are not supported by this model",
          "image_url is only supported by",
          "model_not_support_vision",
          "模型不支持图片",
          "模型不支持图像",
          "模型不支持视觉",
          "不支持图片输入",
          "不支持图像输入"
        }) if (s.contains(marker)) return true;
    return false;
  }
}
