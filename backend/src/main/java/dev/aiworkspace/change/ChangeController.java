package dev.aiworkspace.change;

import dev.aiworkspace.change.ChangeService.Preview;
import dev.aiworkspace.change.ChangeService.PreviewFile;
import dev.aiworkspace.change.OperationRepository.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ChangeController {

    private final ChangeService changes;
    private final OperationRepository operations;

    ChangeController(ChangeService changes, OperationRepository operations) {
        this.changes = changes;
        this.operations = operations;
    }

    @PostMapping("/api/changes/{id}/apply")
    Applied apply(@PathVariable String id, @Valid @RequestBody ApplyRequest request) {
        return new Applied(changes.apply(id, request.fingerprint()));
    }

    @PostMapping("/api/operations/{id}/undo")
    Preview planUndo(@PathVariable String id) {
        return changes.planUndo(id);
    }

    @GetMapping("/api/operations/{id}/files")
    List<PreviewFile> files(@PathVariable String id) {
        return changes.files(id);
    }

    @GetMapping("/api/operations")
    List<Operation> operations(@RequestParam(required = false) String projectId) {
        return operations.find(projectId, 100);
    }

    record ApplyRequest(@NotBlank String fingerprint) {}

    record Applied(String operationId) {}
}
