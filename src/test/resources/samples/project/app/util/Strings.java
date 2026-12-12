package app.util;

/** String helpers. */
public final class Strings {

    private Strings() {
    }

    public static String padRight(String text, int width) {
        StringBuilder padded = new StringBuilder(text);
        while (padded.length() < width) {
            padded.append(' ');
        }
        return padded.toString();
    }
}
