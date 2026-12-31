package dev.aiworkspace.change;

import java.util.List;
import java.util.Map;

/**
 * O que se pretende gravar, antes da confirmação.
 *
 * @param type identifica o recurso na linha do tempo, como {@code skill.update}
 * @param warnings o que o usuário precisa saber antes de confirmar
 * @param widens amplia permissões; a interface pede uma confirmação própria
 * @param meta dados de quem precisa agir quando a mudança é aplicada ou desfeita, sem segredos
 */
public record Draft(
        String type,
        String projectId,
        String title,
        List<FileChange> files,
        List<String> warnings,
        boolean widens,
        Map<String, String> meta) {

    public static Draft of(String type, String projectId, String title, List<FileChange> files) {
        return new Draft(type, projectId, title, files, List.of(), false, Map.of());
    }

    public Draft warn(List<String> texts) {
        return new Draft(type, projectId, title, files, texts, widens, meta);
    }

    public Draft widening(boolean value) {
        return new Draft(type, projectId, title, files, warnings, value, meta);
    }

    public Draft with(Map<String, String> values) {
        return new Draft(type, projectId, title, files, warnings, widens, values);
    }
}
