package dev.aiworkspace.change;

/**
 * Diz se a mudança em um arquivo amplia o que o Claude faz sem perguntar. Vale para toda gravação,
 * inclusive restaurar e desfazer, porque é consultado ao montar a prévia.
 */
public interface WideningCheck {

    /** Caminhos que não são deste recurso devolvem falso. */
    boolean widens(FileChange change);
}
