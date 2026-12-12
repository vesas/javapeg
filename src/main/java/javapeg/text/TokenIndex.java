package javapeg.text;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The tokens of one file, with lookups by position and by identifier name. */
public final class TokenIndex {

    private final String source;
    private final List<Token> tokens;
    private final int[] starts;
    private final Map<String, List<Token>> identifiers = new HashMap<>();

    public TokenIndex(String source) {
        this.source = source;
        this.tokens = Lexer.lex(source);
        this.starts = new int[tokens.size()];
        for (int k = 0; k < tokens.size(); k++) {
            Token t = tokens.get(k);
            starts[k] = t.start();
            if (t.kind() == Token.Kind.IDENTIFIER) {
                identifiers.computeIfAbsent(t.text(), x -> new ArrayList<>()).add(t);
            }
        }
    }

    public String source() {
        return source;
    }

    public List<Token> tokens() {
        return tokens;
    }

    /** Every identifier (and keyword) that appears in code, outside comments and literals. */
    public Set<String> identifierNames() {
        return Collections.unmodifiableSet(identifiers.keySet());
    }

    public List<Token> occurrences(String name) {
        return identifiers.getOrDefault(name, List.of());
    }

    /** Index of the first token that starts at or after {@code pos}. */
    public int indexAt(int pos) {
        int k = Arrays.binarySearch(starts, pos);
        return k >= 0 ? k : -k - 1;
    }

    public Token firstIdentifier(String name, int from, int to) {
        for (Token t : occurrences(name)) {
            if (t.start() >= from && t.end() <= to) return t;
        }
        return null;
    }

    public Token lastIdentifier(String name, int from, int to) {
        Token found = null;
        for (Token t : occurrences(name)) {
            if (t.start() >= from && t.end() <= to) found = t;
        }
        return found;
    }

    public Token firstSymbol(char c, int from, int to) {
        for (int k = indexAt(from); k < tokens.size() && tokens.get(k).start() < to; k++) {
            if (tokens.get(k).isSymbol(c)) return tokens.get(k);
        }
        return null;
    }

    /** The non-whitespace, non-comment tokens inside [from, to). */
    public List<Token> significant(int from, int to) {
        List<Token> out = new ArrayList<>();
        for (int k = indexAt(from); k < tokens.size() && tokens.get(k).end() <= to; k++) {
            if (!tokens.get(k).isTrivia()) out.add(tokens.get(k));
        }
        return out;
    }

    /** True if {@code name} appears as an identifier anywhere outside [from, to). */
    public boolean usedOutside(String name, int from, int to) {
        for (Token t : occurrences(name)) {
            if (t.start() < from || t.start() >= to) return true;
        }
        return false;
    }
}
