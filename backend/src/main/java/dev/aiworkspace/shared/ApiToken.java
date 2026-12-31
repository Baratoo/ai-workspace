package dev.aiworkspace.shared;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Segredo de uma execução, compartilhado apenas com a camada desktop. */
public final class ApiToken {

    private static final int MIN_LENGTH = 43; // 256 bits em base64url

    private final byte[] value;

    public ApiToken(String value) {
        if (value == null || value.length() < MIN_LENGTH) {
            throw new IllegalArgumentException("Token da API ausente ou curto demais");
        }
        this.value = value.getBytes(StandardCharsets.UTF_8);
    }

    boolean matches(String candidate) {
        return candidate != null
                && MessageDigest.isEqual(value, candidate.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public String toString() {
        return "ApiToken[***]";
    }
}
