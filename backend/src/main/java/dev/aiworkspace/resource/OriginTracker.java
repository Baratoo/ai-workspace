package dev.aiworkspace.resource;

import dev.aiworkspace.change.ChangeListener;
import dev.aiworkspace.change.Draft;
import dev.aiworkspace.resource.ImportedSkillRepository.ImportedSkill;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Mantém a origem das Skills importadas em dia quando uma operação é aplicada ou desfeita. */
@Component
class OriginTracker implements ChangeListener {

    private static final String ROOT = "origin.root";
    private static final String NAME = "origin.name";

    private final ImportedSkillRepository repository;

    OriginTracker(ImportedSkillRepository repository) {
        this.repository = repository;
    }

    static Map<String, String> meta(
            Path root, String name, ImportedSkill after, ImportedSkill before) {
        var meta = new HashMap<String, String>();
        meta.put(ROOT, root.toString());
        meta.put(NAME, name);
        put(meta, "origin.after.", after);
        put(meta, "origin.before.", before);
        return meta;
    }

    @Override
    public void applied(Draft draft) {
        save(draft, "origin.after.");
    }

    @Override
    public void undone(Draft draft) {
        save(draft, "origin.before.");
    }

    private void save(Draft draft, String prefix) {
        var meta = draft.meta();
        if (!meta.containsKey(ROOT)) {
            return;
        }
        repository
                .findInstalled(meta.get(ROOT), meta.get(NAME))
                .ifPresent(old -> repository.delete(old.id()));
        if (meta.containsKey(prefix + "url")) {
            repository.insert(
                    new ImportedSkill(
                            UUID.randomUUID().toString(),
                            meta.get(ROOT),
                            meta.get(NAME),
                            meta.get(prefix + "url"),
                            meta.get(prefix + "commit"),
                            meta.get(prefix + "ref"),
                            meta.get(prefix + "fingerprint"),
                            Instant.parse(meta.get(prefix + "installedAt")),
                            null));
        }
    }

    private static void put(Map<String, String> meta, String prefix, ImportedSkill skill) {
        if (skill != null) {
            meta.put(prefix + "url", skill.sourceUrl());
            meta.put(prefix + "commit", skill.commit());
            meta.put(prefix + "fingerprint", skill.fingerprint());
            meta.put(prefix + "installedAt", skill.installedAt().toString());
            if (skill.ref() != null) {
                meta.put(prefix + "ref", skill.ref());
            }
        }
    }
}
