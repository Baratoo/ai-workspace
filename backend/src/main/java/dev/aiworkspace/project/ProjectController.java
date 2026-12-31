package dev.aiworkspace.project;

import dev.aiworkspace.project.ProjectService.Candidates;
import dev.aiworkspace.project.ProjectService.ProjectSummary;
import dev.aiworkspace.workspace.DirectoryLister;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ProjectController {

    private final ProjectService service;
    private final DirectoryLister lister;

    ProjectController(ProjectService service, DirectoryLister lister) {
        this.service = service;
        this.lister = lister;
    }

    @GetMapping("/api/projects")
    List<ProjectSummary> findAll() {
        return service.findAll();
    }

    /** Só a camada desktop chama, após o seletor nativo; o proxy bloqueia a interface. */
    @PostMapping("/api/projects/individual")
    @ResponseStatus(HttpStatus.CREATED)
    ProjectSummary addIndividual(@Valid @RequestBody AddIndividualRequest request) {
        return service.addIndividual(request.path());
    }

    /** Só a camada desktop chama, para abrir a pasta em outro programa. */
    @GetMapping("/api/projects/{id}/location")
    Location location(@PathVariable String id) {
        return new Location(service.root(id).toString());
    }

    @GetMapping("/api/authorized-directories/{id}/candidates")
    Candidates candidates(@PathVariable String id) {
        return service.discover(id);
    }

    @PostMapping("/api/authorized-directories/{id}/projects")
    @ResponseStatus(HttpStatus.CREATED)
    List<ProjectSummary> add(@PathVariable String id, @Valid @RequestBody AddRequest request) {
        return service.addFrom(id, request.paths());
    }

    @GetMapping("/api/projects/{id}/entries")
    DirectoryLister.Listing entries(
            @PathVariable String id, @RequestParam(defaultValue = "") String path) {
        return lister.list(service.root(id), path);
    }

    @DeleteMapping("/api/projects/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable String id) {
        service.remove(id);
    }

    record AddIndividualRequest(@NotBlank String path) {}

    record AddRequest(@NotNull @Size(min = 1, max = 500) List<@NotNull String> paths) {}

    record Location(String path) {}
}
