package ai.invariai.audit.security;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class PayloadCipher {

    private static final String PREFIX = "enc:v1:";
    private static final int NONCE_LENGTH = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final boolean allowLegacyPlaintext;
    private final SecureRandom secureRandom = new SecureRandom();

    public PayloadCipher(
            @Value("${audit.encryption.key}") String base64Key,
            @Value("${audit.encryption.allow-legacy-plaintext:true}") boolean allowLegacyPlaintext) {
        byte[] keyBytes = Base64.getDecoder().decode(base64Key);
        if (keyBytes.length != 32) {
            throw new IllegalArgumentException("AUDIT_ENCRYPTION_KEY must decode to exactly 32 bytes.");
        }
        this.key = new SecretKeySpec(keyBytes, "AES");
        this.allowLegacyPlaintext = allowLegacyPlaintext;
        Arrays.fill(keyBytes, (byte) 0);
    }

    public String encrypt(String plaintext, String context) {
        byte[] nonce = new byte[NONCE_LENGTH];
        secureRandom.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(context.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return PREFIX + Base64.getEncoder().encodeToString(
                    ByteBuffer.allocate(nonce.length + ciphertext.length).put(nonce).put(ciphertext).array());
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Could not encrypt audit payload.", exception);
        }
    }

    public String decrypt(String storedValue, String context) {
        if (!storedValue.startsWith(PREFIX)) {
            if (allowLegacyPlaintext) {
                // Backward compatibility for local development rows created before encryption was enabled.
                return storedValue;
            }
            throw new IllegalArgumentException("Unencrypted audit payloads are disabled in this profile.");
        }
        byte[] packed = Base64.getDecoder().decode(storedValue.substring(PREFIX.length()));
        if (packed.length <= NONCE_LENGTH) {
            throw new IllegalArgumentException("Encrypted payload is truncated.");
        }
        byte[] nonce = Arrays.copyOfRange(packed, 0, NONCE_LENGTH);
        byte[] ciphertext = Arrays.copyOfRange(packed, NONCE_LENGTH, packed.length);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(context.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            byte[] plaintext = cipher.doFinal(ciphertext);
            return new String(plaintext, java.nio.charset.StandardCharsets.UTF_8);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Audit payload authentication or decryption failed.", exception);
        }
    }
}
