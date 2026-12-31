package dev.aiworkspace.change;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Na abertura, descarta operações antigas e o conteúdo que só elas usavam. */
@Component
class ChangeCleanup {

    private final OperationRepository operations;
    private final ObjectStore objects;

    ChangeCleanup(OperationRepository operations, ObjectStore objects) {
        this.operations = operations;
        this.objects = objects;
    }

    @EventListener(ApplicationReadyEvent.class)
    void clean() {
        operations.trim();
        objects.retainOnly(operations.objects());
    }
}
