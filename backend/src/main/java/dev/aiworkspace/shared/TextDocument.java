package dev.aiworkspace.shared;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;

/**
 * Texto editável e o que é preciso para devolvê-lo ao disco sem mudar o que o usuário não mudou:
 * marca BOM e final de linha. Na memória, as linhas terminam sempre em {@code \n}.
 */
public record TextDocument(String text, boolean bom, boolean windowsLines, String problem) {

    public static final int MAX_BYTES = 512 * 1024;
    private static final String BOM = "\uFEFF";

    public static TextDocument empty() {
        return new TextDocument("", false, false, null);
    }

    public static TextDocument decode(byte[] content) {
        if (content.length > MAX_BYTES) {
            return unreadable("O arquivo tem mais de 512 KB.");
        }
        String raw;
        try {
            raw = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content)).toString();
        } catch (CharacterCodingException e) {
            return unreadable("O arquivo não está em UTF-8.");
        }
        if (raw.indexOf('\0') >= 0) {
            return unreadable("O arquivo não é de texto.");
        }
        var bom = raw.startsWith(BOM);
        var body = bom ? raw.substring(1) : raw;
        var normalized = body.replace("\r\n", "\n");
        var windowsLines = normalized.length() != body.length();
        var restored = windowsLines ? normalized.replace("\n", "\r\n") : normalized;
        var mixed = normalized.indexOf('\r') >= 0 || !restored.equals(body);
        return new TextDocument(
                normalized,
                bom,
                windowsLines,
                mixed ? "O arquivo mistura finais de linha do Windows e do Unix." : null);
    }

    /** Bytes do texto novo no mesmo formato deste documento. */
    public byte[] encode(String newText) {
        var lines = newText.replace("\r\n", "\n");
        return ((bom ? BOM : "") + (windowsLines ? lines.replace("\n", "\r\n") : lines))
                .getBytes(StandardCharsets.UTF_8);
    }

    private static TextDocument unreadable(String problem) {
        return new TextDocument("", false, false, problem);
    }
}
