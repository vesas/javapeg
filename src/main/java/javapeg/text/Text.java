package javapeg.text;

import javapeg.edit.Edit;

/** Layout helpers, so that removed code does not leave holes behind. */
public final class Text {

    private Text() {
    }

    /**
     * An edit that removes [start, end). If the range is alone on its lines, the lines go too.
     * If code is left on both sides, a single space or line break keeps the tokens apart.
     */
    public static Edit delete(String path, String s, int start, int end) {
        int n = s.length();
        int lineStart = s.lastIndexOf('\n', start - 1) + 1;
        int lineEnd = s.indexOf('\n', end);
        if (lineEnd < 0) lineEnd = n;
        boolean blankBefore = isBlank(s, lineStart, start);
        boolean blankAfter = isBlank(s, end, lineEnd);
        if (blankBefore && blankAfter) {
            return new Edit(path, lineStart, Math.min(lineEnd + 1, n), "");
        }
        int b = start;
        while (b > lineStart && isHorizontalSpace(s.charAt(b - 1))) b--;
        int e = end;
        while (e < lineEnd && isHorizontalSpace(s.charAt(e))) e++;
        if (blankBefore) return new Edit(path, start, e, "");
        if (blankAfter) return new Edit(path, b, end, "");
        if (s.substring(start, end).indexOf('\n') >= 0) {
            return new Edit(path, b, e, lineSeparator(s) + indentAt(s, end));
        }
        boolean space = !isSeparator(s.charAt(b - 1)) && !isSeparator(s.charAt(e));
        return new Edit(path, b, e, space ? " " : "");
    }

    /** The leading whitespace of the line that contains {@code pos}. */
    public static String indentAt(String s, int pos) {
        int lineStart = s.lastIndexOf('\n', pos - 1) + 1;
        int e = lineStart;
        while (e < s.length() && isHorizontalSpace(s.charAt(e))) e++;
        return s.substring(lineStart, e);
    }

    public static String lineSeparator(String s) {
        return s.contains("\r\n") ? "\r\n" : "\n";
    }

    public static String indentUnit(String indent) {
        return indent.indexOf('\t') >= 0 ? "\t" : "    ";
    }

    public static int skipHorizontalSpace(String s, int pos) {
        while (pos < s.length() && isHorizontalSpace(s.charAt(pos))) pos++;
        return pos;
    }

    private static boolean isBlank(String s, int from, int to) {
        for (int i = from; i < to; i++) {
            if (!Character.isWhitespace(s.charAt(i))) return false;
        }
        return true;
    }

    private static boolean isHorizontalSpace(char c) {
        return c == ' ' || c == '\t';
    }

    private static boolean isSeparator(char c) {
        return "(){}[];,.".indexOf(c) >= 0;
    }
}
