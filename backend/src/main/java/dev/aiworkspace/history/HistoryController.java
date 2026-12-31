package dev.aiworkspace.history;

import dev.aiworkspace.git.GitService.FileVersions;
import dev.aiworkspace.history.AiChange.Kind;
import dev.aiworkspace.history.TimelineService.Filter;
import dev.aiworkspace.history.TimelineService.Timeline;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HistoryController {

    private final TimelineService timeline;
    private final LocalHistory local;

    HistoryController(TimelineService timeline, LocalHistory local) {
        this.timeline = timeline;
        this.local = local;
    }

    /**
     * @param before para continuar, a data do último item recebido
     */
    @GetMapping("/api/timeline")
    Timeline timeline(
            @RequestParam(required = false) String projectId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant before,
            @RequestParam(required = false) Set<Kind> kinds,
            @RequestParam(defaultValue = "false") boolean code,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
        return timeline.read(
                new Filter(
                        projectId,
                        from == null ? Instant.EPOCH : from,
                        before == null ? Instant.now().plusSeconds(60) : before,
                        kinds == null ? Set.of() : kinds,
                        code,
                        limit));
    }

    @GetMapping("/api/timeline/local/{id}")
    FileVersions localVersions(@PathVariable long id) {
        return local.versions(id);
    }

    @GetMapping("/api/projects/{projectId}/history/compare")
    List<AiChange> compare(
            @PathVariable String projectId, @RequestParam String from, @RequestParam String to) {
        return timeline.compare(projectId, from, to);
    }
}
