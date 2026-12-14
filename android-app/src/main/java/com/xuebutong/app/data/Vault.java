package com.xuebutong.app.data;

import android.security.keystore.*;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** 只把随机加密密钥交给系统保管，配置文件仅写入密文和随机 IV。 */
final class Vault {
  private static final String ID = "xbt.models.v7";

  private static synchronized SecretKey key(boolean create) throws Exception {
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    if (ks.containsAlias(ID)) return (SecretKey) ks.getKey(ID, null);
    if (!create) throw new IllegalStateException();
    KeyGenerator gen = KeyGenerator.getInstance("AES", "AndroidKeyStore");
    gen.init(
        new KeyGenParameterSpec.Builder(
                ID, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build());
    return gen.generateKey();
  }

  static String seal(String text) throws Exception {
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.ENCRYPT_MODE, key(true));
    return Base64.encodeToString(c.getIV(), 2)
        + "."
        + Base64.encodeToString(c.doFinal(text.getBytes(StandardCharsets.UTF_8)), 2);
  }

  static String open(String value) throws Exception {
    String[] parts = value.split("\\.");
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(128, Base64.decode(parts[0], 2)));
    return new String(c.doFinal(Base64.decode(parts[1], 2)), StandardCharsets.UTF_8);
  }
}
