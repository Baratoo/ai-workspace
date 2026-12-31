package dev.aiworkspace.change;

import java.util.HashSet;
import java.util.List;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Na abertura, recupera o que ficou pela metade e descarta operações antigas e o conteúdo que só
 * elas usavam.
 */
@Component
class ChangeCleanup {

    private final List<ObjectReferences> references;
    private final ObjectStore objects;
    private final ChangeService changes;

    ChangeCleanup(List<ObjectReferences> references, ObjectStore objects, ChangeService changes) {
        this.references = references;
        this.objects = objects;
        this.changes = changes;
    }

    @EventListener(ApplicationReadyEvent.class)
    void clean() {
        changes.recover(); // antes da limpeza, que não pode levar os originais
        var used = new HashSet<String>();
        references.forEach(reference -> used.addAll(reference.objects()));
        objects.retainOnly(used);
    }
}
