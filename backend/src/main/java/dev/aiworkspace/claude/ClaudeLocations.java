package dev.aiworkspace.claude;

import dev.aiworkspace.shared.AppSettings;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Onde ficam as configurações pessoais e da organização.
 *
 * <p>A pasta pessoal está fora das pastas autorizadas e só é entregue depois do consentimento. A da
 * organização é pública na máquina e nunca é alterada.
 */
@Component
public class ClaudeLocations {

    private static final String CONSENT = "personal-config-allowed";

    private static final String WRITE_CONSENT = "personal-config-write-allowed";

    private final AppSettings settings;
    private final Path home;
    private final Path userConfig;
    private final Path managed;

    ClaudeLocations(
            AppSettings settings,
            @Value("${app.claude-home}") Path home,
            @Value("${app.claude-json}") Path userConfig,
            @Value("${app.managed-dir}") Path managed) {
        this.settings = settings;
        this.home = home;
        this.userConfig = userConfig;
        this.managed = managed;
    }

    public boolean personalAllowed() {
        return settings.find(CONSENT).isPresent();
    }

    /** Gravar exige permissão própria, além da de leitura. */
    public boolean personalWriteAllowed() {
        return personalAllowed() && settings.find(WRITE_CONSENT).isPresent();
    }

    void allowPersonalWrite(boolean allowed) {
        if (allowed && personalAllowed()) {
            settings.save(WRITE_CONSENT, "true");
        } else {
            settings.delete(WRITE_CONSENT);
        }
    }

    public Optional<Path> personalWritable() {
        return personalWriteAllowed() ? real(home) : Optional.empty();
    }

    void allowPersonal(boolean allowed) {
        if (allowed) {
            settings.save(CONSENT, "true");
        } else {
            settings.delete(CONSENT);
            settings.delete(WRITE_CONSENT);
        }
    }

    /**
     * Se a pasta é a configuração pessoal, está dentro dela ou a tem como {@code .claude}, como a
     * pasta do usuário. Só compara caminhos; não depende da permissão de leitura.
     */
    public boolean isPersonal(Path folder) {
        var personal = real(home).orElse(null);
        return personal != null
                && (folder.startsWith(personal)
                        || real(folder.resolve(".claude"))
                                .filter(path -> path.startsWith(personal))
                                .isPresent());
    }

    Path homePath() {
        return home;
    }

    /** {@code ~/.claude}, se o usuário permitiu e a pasta existe. */
    public Optional<Path> personal() {
        return personalAllowed() ? real(home) : Optional.empty();
    }

    /** {@code ~/.claude.json}: tem dados de conta; leia só com {@link McpReader}. */
    Optional<Path> userConfig() {
        return personalAllowed()
                ? real(userConfig.getParent())
                        .map(folder -> folder.resolve(userConfig.getFileName()))
                : Optional.empty();
    }

    public Optional<Path> managed() {
        return real(managed);
    }

    private static Optional<Path> real(Path path) {
        try {
            return Optional.of(path.toRealPath());
        } catch (IOException e) {
            return Optional.empty();
        }
    }
}
