package dev.aiworkspace.change;

import java.util.Set;

/** Quem guarda conteúdo no {@link ObjectStore} informa aqui o que ainda usa. */
public interface ObjectReferences {

    Set<String> objects();
}
