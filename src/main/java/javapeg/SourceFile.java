package javapeg;

/**
 * One Java source file.
 *
 * @param path    path relative to the source root, with '/' separators (for example {@code com/acme/Foo.java})
 * @param content the full text of the file
 */
public record SourceFile(String path, String content) {

    public SourceFile withContent(String newContent) {
        return new SourceFile(path, newContent);
    }

    /** The file name without directories, for example {@code Foo.java}. */
    public String fileName() {
        return path.substring(path.lastIndexOf('/') + 1);
    }
}
