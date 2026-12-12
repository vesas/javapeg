package javapeg.text;

import java.util.ArrayList;
import java.util.List;

/**
 * A small Java lexer. javac's tree has no comments and no exact name positions, so the passes
 * use this to find comments, identifiers and literals. Keywords come out as identifiers.
 */
public final class Lexer {

    private Lexer() {
    }

    public static List<Token> lex(String s) {
        List<Token> out = new ArrayList<>();
        int n = s.length();
        int i = 0;
        while (i < n) {
            char c = s.charAt(i);
            int start = i;
            Token.Kind kind;
            if (isSpace(c)) {
                while (i < n && isSpace(s.charAt(i))) i++;
                kind = Token.Kind.WHITESPACE;
            } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '/') {
                while (i < n && s.charAt(i) != '\n' && s.charAt(i) != '\r') i++;
                kind = Token.Kind.LINE_COMMENT;
            } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '*') {
                int close = s.indexOf("*/", i + 2);
                i = close < 0 ? n : close + 2;
                kind = Token.Kind.BLOCK_COMMENT;
            } else if (s.startsWith("\"\"\"", i)) {
                i = textBlockEnd(s, i + 3);
                kind = Token.Kind.LITERAL;
            } else if (c == '"' || c == '\'') {
                i = quotedEnd(s, i + 1, c);
                kind = Token.Kind.LITERAL;
            } else if (Character.isJavaIdentifierStart(c)) {
                i++;
                while (i < n && Character.isJavaIdentifierPart(s.charAt(i))) i++;
                kind = Token.Kind.IDENTIFIER;
            } else if (isDigit(c) || (c == '.' && i + 1 < n && isDigit(s.charAt(i + 1)))) {
                i = numberEnd(s, i);
                kind = Token.Kind.LITERAL;
            } else {
                i++;
                kind = Token.Kind.SYMBOL;
            }
            out.add(new Token(kind, start, i, s.substring(start, i)));
        }
        return out;
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f';
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static int textBlockEnd(String s, int i) {
        int n = s.length();
        while (i < n) {
            if (s.charAt(i) == '\\') {
                i += 2;
            } else if (s.startsWith("\"\"\"", i)) {
                return i + 3;
            } else {
                i++;
            }
        }
        return n;
    }

    private static int quotedEnd(String s, int i, char quote) {
        int n = s.length();
        while (i < n) {
            char ch = s.charAt(i);
            if (ch == '\\') {
                i += 2;
            } else if (ch == quote) {
                return i + 1;
            } else if (ch == '\n') {
                return i;
            } else {
                i++;
            }
        }
        return Math.min(i, n);
    }

    private static int numberEnd(String s, int i) {
        int n = s.length();
        boolean hex = s.charAt(i) == '0' && i + 1 < n && (s.charAt(i + 1) == 'x' || s.charAt(i + 1) == 'X');
        i++;
        while (i < n) {
            char d = s.charAt(i);
            if (d == '.') {
                i++;
                continue;
            }
            if (!Character.isJavaIdentifierPart(d)) break;
            i++;
            boolean exponent = hex ? (d == 'p' || d == 'P') : (d == 'e' || d == 'E');
            if (exponent && i < n && (s.charAt(i) == '+' || s.charAt(i) == '-')) i++;
        }
        return i;
    }
}
