package dev.aiworkspace.skill;

import dev.aiworkspace.claude.ClaudeLocations;
import dev.aiworkspace.claude.FrontMatter;
import dev.aiworkspace.project.ProjectService;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.skill.GitHubClient.TreeEntry;
import dev.aiworkspace.skill.ImportedSkillRepository.ImportedSkill;
import dev.aiworkspace.skill.InstalledSkillService.Entry;
import dev.aiworkspace.skill.InstalledSkillService.FileContent;
import dev.aiworkspace.workspace.FolderInstaller;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Importa uma Skill em três passos: abrir o repositório, baixar e inspecionar, instalar.
 *
 * <p>Os arquivos ficam na memória entre os passos. O que é instalado é o que foi mostrado, provado
 * pela impressão digital que a interface devolve.
 */
@Service
class SkillImportService {

    static final int MAX_FILES = 200;
    static final long MAX_FILE_BYTES = 1024 * 1024;
    static final long MAX_TOTAL_BYTES = 10 * 1024 * 1024;
    private static final int MAX_SESSIONS = 4;
    private static final String SKILL_FILE = "SKILL.md";
    static final String SKILLS_FOLDER = ".claude/skills/";

    private final GitHubClient github;
    private final ProjectService projects;
    private final ClaudeLocations locations;
    private final FolderInstaller installer;
    private final ImportedSkillRepository repository;

    /** As mais antigas saem quando o limite é atingido. */
    private final Map<String, Session> sessions =
            new LinkedHashMap<>() {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Session> eldest) {
                    return size() > MAX_SESSIONS;
                }
            };

    SkillImportService(
            GitHubClient github,
            ProjectService projects,
            ClaudeLocations locations,
            FolderInstaller installer,
            ImportedSkillRepository repository) {
        this.github = github;
        this.projects = projects;
        this.locations = locations;
        this.installer = installer;
        this.repository = repository;
    }

    private record Session(
            String projectId,
            GitHubUrl url,
            String commit,
            List<TreeEntry> tree,
            Prepared prepared) {}

    private record Prepared(
            String path, String name, List<SkillFile> files, String fingerprint, boolean blocked) {}

    record Source(String id, String repository, String commit, List<Candidate> skills) {}

    /** {@code path} é a pasta dentro do repositório; vazio é a raiz. */
    record Candidate(String path, String name) {}

    record Preview(
            String name,
            String description,
            List<Entry> files,
            boolean truncated,
            List<SkillInspector.Finding> findings,
            String fingerprint,
            boolean alreadyExists,
            boolean personalWins) {}

    Source open(String projectId, String text) {
        projects.root(projectId); // o projeto precisa existir antes de qualquer acesso à rede
        var url = GitHubUrl.parse(text);
        var reference = resolve(url);
        var tree = github.tree(url.owner(), url.repository(), reference.commit());
        var folder = String.join("/", reference.folder());
        if (folder.equals(SKILL_FILE) || folder.endsWith("/" + SKILL_FILE)) {
            folder = parent(folder);
        }
        var skills = skillsIn(tree, folder, url.repository());
        if (skills.isEmpty()) {
            throw ApiException.rejected(
                    "NO_SKILL", "Nenhum arquivo SKILL.md foi encontrado nesse endereço.");
        }
        var id = UUID.randomUUID().toString();
        save(id, new Session(projectId, url, reference.commit(), tree, null));
        return new Source(id, url.owner() + "/" + url.repository(), reference.commit(), skills);
    }

    Preview prepare(String projectId, String id, String path) {
        var session = session(projectId, id);
        var known =
                skillsIn(session.tree(), "", session.url().repository()).stream()
                        .anyMatch(candidate -> candidate.path().equals(path));
        if (!known) {
            throw ApiException.notFound("Skill não encontrada no repositório.");
        }
        var entries = filesOf(session.tree(), path);
        var names = entries.stream().map(entry -> relative(path, entry.path())).toList();
        var contents =
                github.download(
                        session.url().owner(),
                        session.url().repository(),
                        session.commit(),
                        entries);
        var files = new ArrayList<SkillFile>();
        for (var index = 0; index < names.size(); index++) {
            files.add(new SkillFile(names.get(index), contents.get(index)));
        }
        var header =
                files.stream()
                        .filter(file -> file.path().equals(SKILL_FILE))
                        .map(file -> FrontMatter.parse(file.text()))
                        .findFirst()
                        .orElseThrow();
        var name = path.isEmpty() ? rootName(header, session.url()) : lastSegment(path);
        SkillPaths.requireValidName(name);
        var findings = SkillInspector.inspect(files);
        var blocked =
                findings.stream()
                        .anyMatch(finding -> finding.level() == SkillInspector.Level.BLOCKING);
        var fingerprint = SkillFile.fingerprint(files);
        save(
                id,
                new Session(
                        projectId,
                        session.url(),
                        session.commit(),
                        session.tree(),
                        new Prepared(path, name, files, fingerprint, blocked)));
        return new Preview(
                name,
                header.text("description"),
                files.stream()
                        .map(file -> new Entry(file.path(), (long) file.content().length, true))
                        .toList(),
                false,
                findings,
                fingerprint,
                installer.exists(projects.root(projectId), SKILLS_FOLDER + name),
                locations
                        .personal()
                        .filter(home -> Files.exists(home.resolve("skills").resolve(name)))
                        .isPresent());
    }

    FileContent file(String projectId, String id, String path) {
        return prepared(projectId, id).files().stream()
                .filter(file -> file.path().equals(path))
                .findFirst()
                .map(file ->
                        file.isText()
                                ? new FileContent(file.text(), null)
                                : new FileContent(null, "Este arquivo é binário."))
                .orElseThrow(() -> ApiException.notFound("Arquivo não encontrado."));
    }

    @Transactional
    String install(String projectId, String id, String fingerprint) {
        var session = session(projectId, id);
        var prepared = prepared(projectId, id);
        if (!prepared.fingerprint().equals(fingerprint)) {
            throw ApiException.conflict(
                    "NOT_INSPECTED", "O conteúdo mudou depois da inspeção. Inspecione de novo.");
        }
        if (prepared.blocked()) {
            throw ApiException.rejected("BLOCKED", "Esta Skill não pode ser instalada.");
        }
        var root = projects.root(projectId);
        var target = SKILLS_FOLDER + prepared.name();
        if (!installer.exists(root, target)) {
            // A pasta foi apagada por fora; o registro antigo não vale mais.
            repository
                    .findInstalled(root.toString(), prepared.name())
                    .ifPresent(old -> repository.delete(old.id()));
            repository.insert(
                    new ImportedSkill(
                            UUID.randomUUID().toString(),
                            root.toString(),
                            prepared.name(),
                            sourceUrl(session, prepared.path()),
                            session.commit(),
                            fingerprint,
                            Instant.now(),
                            null));
        }
        // Se a criação falhar, a exceção desfaz o registro.
        installer.create(root, target, asMap(prepared.files()));
        synchronized (sessions) {
            sessions.remove(id);
        }
        return prepared.name();
    }

    private static Map<String, byte[]> asMap(List<SkillFile> files) {
        var map = new LinkedHashMap<String, byte[]>();
        files.forEach(file -> map.put(file.path(), file.content()));
        return map;
    }

    // Referência e árvore ----------------------------------------------------------------------

    private record Reference(String commit, List<String> folder) {}

    /** "feat/x/pasta" pode ser branch "feat" ou "feat/x": tenta do menor para o maior. */
    private Reference resolve(GitHubUrl url) {
        if (url.rest().isEmpty()) {
            var commit = github.findCommit(url.owner(), url.repository(), "HEAD");
            if (commit != null) {
                return new Reference(commit, List.of());
            }
        }
        for (var size = 1; size <= Math.min(4, url.rest().size()); size++) {
            var name = String.join("/", url.rest().subList(0, size));
            var commit = github.findCommit(url.owner(), url.repository(), name);
            if (commit != null) {
                return new Reference(commit, url.rest().subList(size, url.rest().size()));
            }
        }
        throw ApiException.notFound(
                "Repositório ou branch não encontrado. Repositórios privados não são aceitos.");
    }

    /** Se a própria pasta é uma Skill, só ela; senão, todas as que estão abaixo. */
    private static List<Candidate> skillsIn(
            List<TreeEntry> tree, String folder, String repository) {
        var skills =
                tree.stream()
                        .filter(entry -> entry.type().equals("blob"))
                        .map(TreeEntry::path)
                        .filter(path -> lastSegment(path).equals(SKILL_FILE))
                        .map(SkillImportService::parent)
                        .filter(path -> isInside(folder, path))
                        .map(path ->
                                new Candidate(
                                        path, path.isEmpty() ? repository : lastSegment(path)))
                        .toList();
        return folder.isEmpty()
                ? skills
                : skills.stream()
                        .filter(skill -> skill.path().equals(folder))
                        .findFirst()
                        .map(List::of)
                        .orElse(skills);
    }

    private static List<TreeEntry> filesOf(List<TreeEntry> tree, String folder) {
        var entries =
                tree.stream()
                        .filter(entry -> !entry.type().equals("tree"))
                        .filter(entry -> isInside(folder, entry.path()))
                        .toList();
        if (entries.stream()
                .anyMatch(entry ->
                        !entry.type().equals("blob")
                                || entry.size() == null
                                || !(entry.mode().equals("100644")
                                        || entry.mode().equals("100755")))) {
            throw ApiException.rejected(
                    "HAS_LINK", "A Skill contém links ou submódulos e não pode ser importada.");
        }
        if (entries.size() > MAX_FILES
                || entries.stream().anyMatch(entry -> entry.size() > MAX_FILE_BYTES)
                || entries.stream().mapToLong(TreeEntry::size).sum() > MAX_TOTAL_BYTES) {
            throw ApiException.rejected(
                    "TOO_LARGE",
                    "A Skill passa do limite de 200 arquivos, 1 MB por arquivo ou 10 MB no total.");
        }
        SkillPaths.requireSafe(
                entries.stream().map(entry -> relative(folder, entry.path())).toList());
        return entries;
    }

    private static String rootName(FrontMatter header, GitHubUrl url) {
        var name = header.text("name");
        return name == null ? url.repository() : name;
    }

    private static String sourceUrl(Session session, String path) {
        var url =
                "https://github.com/"
                        + session.url().owner()
                        + "/"
                        + session.url().repository()
                        + "/tree/"
                        + session.commit();
        return path.isEmpty() ? url : url + "/" + path.replace(" ", "%20");
    }

    private static boolean isInside(String folder, String path) {
        return folder.isEmpty() || path.equals(folder) || path.startsWith(folder + "/");
    }

    private static String relative(String folder, String path) {
        return folder.isEmpty() ? path : path.substring(folder.length() + 1);
    }

    private static String parent(String path) {
        var slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash);
    }

    private static String lastSegment(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    // Sessões ------------------------------------------------------------------------------------

    private void save(String id, Session session) {
        synchronized (sessions) {
            sessions.put(id, session);
        }
    }

    private Session session(String projectId, String id) {
        synchronized (sessions) {
            var session = sessions.get(id);
            if (session == null || !session.projectId().equals(projectId)) {
                throw ApiException.notFound("Esta importação expirou. Abra o endereço de novo.");
            }
            return session;
        }
    }

    private Prepared prepared(String projectId, String id) {
        var prepared = session(projectId, id).prepared();
        if (prepared == null) {
            throw ApiException.conflict("NOT_INSPECTED", "Inspecione a Skill antes de continuar.");
        }
        return prepared;
    }
}
