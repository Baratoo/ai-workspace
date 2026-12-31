package dev.aiworkspace.workspace;

/** Item de uma pasta. Links e junctions são informados, nunca seguidos. */
public record DirectoryEntry(String name, Type type, Long size) {

    public enum Type {
        DIRECTORY,
        FILE,
        LINK
    }
}
