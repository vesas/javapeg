package javapeg.pass;

import java.util.Set;

/** Hands out a, b, ..., z, aa, ab, ... skipping keywords and names already taken. */
final class NameGenerator {

    private static final Set<String> RESERVED = Set.of(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
            "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float",
            "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native",
            "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
            "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void",
            "volatile", "while", "true", "false", "null", "var", "yield", "record", "sealed", "permits",
            "when", "module", "open", "opens", "exports", "requires", "uses", "provides", "to", "with",
            "transitive");

    private final Set<String> taken;
    private int next;

    /** @param taken names that must not be used, usually every identifier in the file */
    NameGenerator(Set<String> taken) {
        this.taken = taken;
    }

    String next() {
        while (true) {
            String name = encode(next++);
            if (!RESERVED.contains(name) && !taken.contains(name)) return name;
        }
    }

    static String encode(int index) {
        StringBuilder sb = new StringBuilder();
        int i = index + 1;
        while (i > 0) {
            i--;
            sb.append((char) ('a' + i % 26));
            i /= 26;
        }
        return sb.reverse().toString();
    }
}
