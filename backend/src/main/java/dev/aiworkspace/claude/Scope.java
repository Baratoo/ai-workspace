package dev.aiworkspace.claude;

/** De onde uma configuração vem, da maior para a menor precedência em settings.json. */
public enum Scope {
    MANAGED,
    LOCAL,
    PROJECT,
    USER
}
