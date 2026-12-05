package ai.invariai.audit.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class PayloadCipherTest {

    private static final String KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
    private final PayloadCipher cipher = new PayloadCipher(KEY, false);

    @Test
    void encryptsWithRandomNonceAndBindsCiphertextToRecordContext() {
        String first = cipher.encrypt("private transcript", "audit:1:transcript");
        String second = cipher.encrypt("private transcript", "audit:1:transcript");

        assertNotEquals(first, second);
        assertEquals("private transcript", cipher.decrypt(first, "audit:1:transcript"));
        assertThrows(IllegalStateException.class,
                () -> cipher.decrypt(first, "audit:2:transcript"));
    }

    @Test
    void rejectsKeyWithWrongSize() {
        assertThrows(IllegalArgumentException.class, () -> new PayloadCipher("AQ==", false));
    }
}
