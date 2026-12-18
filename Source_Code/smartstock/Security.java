package smartstock;

import java.security.*;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class Security {
  private static final SecureRandom RANDOM = new SecureRandom();

  static Account create(String id, String name, Role role, char[] password, boolean active) {
    if (password == null || password.length < 8 || password.length > 128)
      throw new BusinessException("Use a password of 8 to 128 characters.");
    byte[] salt = new byte[16];
    RANDOM.nextBytes(salt);
    return new Account(
        id,
        name,
        role,
        Base64.getEncoder().encodeToString(salt),
        Base64.getEncoder().encodeToString(derive(password, salt)),
        active);
  }

  static boolean verify(Account a, char[] password) {
    if (password == null || password.length > 128) return false;
    return MessageDigest.isEqual(
        Base64.getDecoder().decode(a.hash()),
        derive(password, Base64.getDecoder().decode(a.salt())));
  }

  private static byte[] derive(char[] password, byte[] salt) {
    PBEKeySpec spec = new PBEKeySpec(password, salt, 210000, 256);
    try {
      return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    } finally {
      spec.clearPassword();
    }
  }
}
