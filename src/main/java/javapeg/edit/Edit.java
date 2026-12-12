package javapeg.edit;

/** Replace [start, end) of the file at {@code path} with {@code text}. */
public record Edit(String path, int start, int end, String text) {
}
