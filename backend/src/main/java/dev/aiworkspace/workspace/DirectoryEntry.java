package dev.aiworkspace.workspace;

/** Item de uma pasta. Links e junctions são informados, nunca seguidos. */
record DirectoryEntry(String name, Type type, Long size) {

    enum Type {
        DIRECTORY,
        FILE,
        LINK
    }
}
