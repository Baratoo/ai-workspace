package dev.aiworkspace.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.GeneralSecurityException;
import org.junit.jupiter.api.Test;

class DataCipherTest {

    private final DataCipher cipher = new DataCipher("A".repeat(43) + "=");

    @Test
    void roundTripsAndReadsUnencryptedContentOfVersion01() throws Exception {
        var content = "conteúdo".getBytes();
        var stored = cipher.encrypt(content);
        assertThat(stored).isNotEqualTo(cipher.encrypt(content));
        assertThat(cipher.decrypt(stored)).isEqualTo(content);
        assertThat(cipher.decrypt(content)).isEqualTo(content);
        assertThat(cipher.decrypt(cipher.encrypt(new byte[0]))).isEmpty();
    }

    @Test
    void refusesTamperedContentAndOtherKeys() {
        var stored = cipher.encrypt("x".getBytes());
        stored[stored.length - 1] ^= 1;
        assertThatThrownBy(() -> cipher.decrypt(stored))
                .isInstanceOf(GeneralSecurityException.class);
        assertThatThrownBy(() ->
                        new DataCipher("A".repeat(42) + "E=")
                                .decrypt(cipher.encrypt("x".getBytes())))
                .isInstanceOf(GeneralSecurityException.class);
        assertThatThrownBy(() -> new DataCipher(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
