package dev.aiworkspace.shared;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Cifra o conteúdo que o aplicativo guarda sobre arquivos do usuário, porque settings.json e
 * .mcp.json podem ter credenciais.
 *
 * <p>A chave vem da camada desktop pelo stdin e é protegida pelo Windows. AES-GCM também detecta
 * conteúdo adulterado.
 */
public final class DataCipher {

    private static final byte[] MAGIC = {'A', 'I', 'W', '1'};
    private static final int IV = 12;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public DataCipher(String base64Key) {
        var bytes = Base64.getDecoder().decode(base64Key == null ? "" : base64Key);
        if (bytes.length != 32) {
            throw new IllegalArgumentException("Chave de dados ausente ou inválida");
        }
        key = new SecretKeySpec(bytes, "AES");
    }

    public byte[] encrypt(byte[] content) {
        try {
            var iv = new byte[IV];
            random.nextBytes(iv);
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            var encrypted = cipher.doFinal(content);
            return ByteBuffer.allocate(MAGIC.length + IV + encrypted.length)
                    .put(MAGIC)
                    .put(iv)
                    .put(encrypted)
                    .array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Conteúdo da versão 0.1, que não era cifrado, é devolvido como está. */
    public byte[] decrypt(byte[] stored) throws GeneralSecurityException {
        if (stored.length < MAGIC.length + IV
                || !Arrays.equals(MAGIC, Arrays.copyOf(stored, MAGIC.length))) {
            return stored;
        }
        var cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, stored, MAGIC.length, IV));
        var start = MAGIC.length + IV;
        return cipher.doFinal(stored, start, stored.length - start);
    }

    /** Nome estável para um conteúdo, sem revelar o hash dele a quem não tem a chave. */
    public String name(byte[] content) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getEncoded(), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(content));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public String toString() {
        return "DataCipher[***]";
    }
}
