package dev.aiworkspace.change;

/** Mantém registros próprios de um recurso em dia. Roda na mesma transação da operação. */
public interface ChangeListener {

    void applied(Draft draft);

    /** {@code draft} é o original, não o inverso. */
    void undone(Draft draft);
}
