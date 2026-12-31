package dev.aiworkspace.claude;

import org.springframework.stereotype.Component;

/**
 * Política da organização guardada no registro do Windows. Java não lê o registro; quem lê é o
 * processo principal do desktop, que entrega o texto a cada início. Fica só em memória.
 */
@Component
class RegistryPolicy {

    static final String MACHINE = "HKLM\\SOFTWARE\\Policies\\ClaudeCode";
    static final String USER = "HKCU\\SOFTWARE\\Policies\\ClaudeCode";

    /** Textos JSON; nulo quando o valor não existe. */
    record Values(String machine, String user) {}

    private volatile Values values = new Values(null, null);

    void set(Values values) {
        this.values = values;
    }

    Values values() {
        return values;
    }
}
