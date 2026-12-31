package dev.aiworkspace.claude;

import dev.aiworkspace.claude.InventoryService.Inventory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ClaudeController {

    private final InventoryService inventory;
    private final ClaudeLocations locations;
    private final RegistryPolicy registry;

    ClaudeController(
            InventoryService inventory, ClaudeLocations locations, RegistryPolicy registry) {
        this.registry = registry;
        this.inventory = inventory;
        this.locations = locations;
    }

    @GetMapping("/api/projects/{id}/inventory")
    Inventory inventory(@PathVariable String id) {
        return inventory.read(id);
    }

    @GetMapping("/api/personal-config")
    PersonalConfig personalConfig() {
        return new PersonalConfig(
                locations.personalAllowed(),
                locations.personalWriteAllowed(),
                locations.homePath().toString());
    }

    /** Só a camada desktop chama, após a confirmação nativa; o proxy bloqueia a interface. */
    @PostMapping("/api/personal-config")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void allow() {
        locations.allowPersonal(true);
    }

    @DeleteMapping("/api/personal-config")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke() {
        locations.allowPersonal(false);
    }

    /** Só a camada desktop chama, após a confirmação nativa; o proxy bloqueia a interface. */
    @PostMapping("/api/personal-config/write")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void allowWrite() {
        locations.allowPersonalWrite(true);
    }

    @DeleteMapping("/api/personal-config/write")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revokeWrite() {
        locations.allowPersonalWrite(false);
    }

    /** Só a camada desktop chama: ela lê o registro do Windows. */
    @PutMapping("/api/registry-policy")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void registryPolicy(@RequestBody RegistryPolicy.Values values) {
        registry.set(values);
    }

    record PersonalConfig(boolean allowed, boolean writable, String path) {}
}
