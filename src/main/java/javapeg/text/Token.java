package javapeg.text;

/** A lexical token. Positions are char offsets into the source text, end exclusive. */
public record Token(Kind kind, int start, int end, String text) {

    public enum Kind { WHITESPACE, LINE_COMMENT, BLOCK_COMMENT, IDENTIFIER, LITERAL, SYMBOL }

    public boolean isComment() {
        return kind == Kind.LINE_COMMENT || kind == Kind.BLOCK_COMMENT;
    }

    public boolean isTrivia() {
        return kind == Kind.WHITESPACE || isComment();
    }

    public boolean isIdentifier(String name) {
        return kind == Kind.IDENTIFIER && text.equals(name);
    }

    public boolean isSymbol(char c) {
        return kind == Kind.SYMBOL && text.length() == 1 && text.charAt(0) == c;
    }
}
