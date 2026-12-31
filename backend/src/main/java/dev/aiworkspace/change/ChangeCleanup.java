package dev.aiworkspace.change;

import java.util.HashSet;
import java.util.List;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Na abertura, descarta operações antigas e o conteúdo que só elas usavam. */
@Component
class ChangeCleanup {

    private final List<ObjectReferences> references;
    private final ObjectStore objects;

    ChangeCleanup(List<ObjectReferences> references, ObjectStore objects) {
        this.references = references;
        this.objects = objects;
    }

    @EventListener(ApplicationReadyEvent.class)
    void clean() {
        var used = new HashSet<String>();
        references.forEach(reference -> used.addAll(reference.objects()));
        objects.retainOnly(used);
    }
}
