package dev.aiworkspace.workspace;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/authorized-directories")
class AuthorizedDirectoryController {

    private final AuthorizedDirectoryService service;

    AuthorizedDirectoryController(AuthorizedDirectoryService service) {
        this.service = service;
    }

    @GetMapping
    List<AuthorizedDirectory> findAll() {
        return service.findAll();
    }

    /** Chamado só pela camada desktop após o seletor nativo; o proxy bloqueia a interface. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    AuthorizedDirectory authorize(@Valid @RequestBody AuthorizeRequest request) {
        return service.authorize(request.path());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable String id) {
        service.revoke(id);
    }

    @GetMapping("/{id}/entries")
    AuthorizedDirectoryService.Listing entries(
            @PathVariable String id, @RequestParam(defaultValue = "") String path) {
        return service.list(id, path);
    }

    record AuthorizeRequest(@NotBlank String path) {}
}
