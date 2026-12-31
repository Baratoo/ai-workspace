package dev.aiworkspace.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Aponta comandos que merecem atenção. Só lê; nada é executado. É uma lista de padrões conhecidos:
 * não apontar nada não quer dizer que o comando é seguro.
 */
final class CommandInspector {

    private static final Map<Pattern, String> RISKS = new LinkedHashMap<>();

    static {
        risk(
                "\\brm\\s+(-\\w*\\s+)*-\\w*[rf]|remove-item\\b.*-recurse|\\b(rd|rmdir|del)\\s+/s|\\bformat\\s+[a-z]:",
                "Apaga arquivos em massa");
        risk(
                "(curl|wget|iwr|irm|invoke-webrequest|invoke-restmethod)\\b.*\\|\\s*(ba|z)?(sh|iex|invoke-expression|python|node)\\b|\\b(iex|invoke-expression)\\b",
                "Baixa e executa código");
        risk(
                "-enc(odedcommand)?\\s+[A-Za-z0-9+/=]{16,}|base64\\s+(-d|--decode)|frombase64string",
                "Esconde o que faz com codificação");
        risk(
                "\\b(curl|wget|iwr|irm|invoke-webrequest|invoke-restmethod|nc|ncat)\\b",
                "Envia ou recebe dados pela rede");
        risk(
                "\\.ssh\\b|\\.env\\b|\\.credentials|\\.aws\\b|id_rsa|\\.pem\\b|\\.key\\b",
                "Toca em arquivos de credenciais");
        risk(
                "dangerously-skip-permissions|bypasspermissions",
                "Desliga as confirmações do Claude Code");
        risk(
                "\\b(sudo|runas|start-process\\b.*-verb\\s+runas)\\b",
                "Pede privilégio de administrador");
        risk(
                "git\\s+(push\\b.*(--force|-f\\b)|reset\\s+--hard|clean\\s+-\\w*f)",
                "Descarta trabalho no Git");
        risk(
                "\\breg(\\.exe)?\\s+(add|delete)|set-executionpolicy|schtasks|new-service",
                "Altera a configuração do Windows");
    }

    private CommandInspector() {}

    static List<String> inspect(String command) {
        var found = new ArrayList<String>();
        RISKS.forEach((pattern, reason) -> {
            if (pattern.matcher(command).find()) {
                found.add(reason);
            }
        });
        return found;
    }

    private static void risk(String pattern, String reason) {
        RISKS.put(Pattern.compile("(?is)" + pattern), reason);
    }
}
