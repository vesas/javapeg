package javapeg.text;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

class LexerTest {

    private static List<String> comments(String source) {
        return Lexer.lex(source).stream().filter(Token::isComment).map(Token::text).toList();
    }

    private static List<String> identifiers(String source) {
        return Lexer.lex(source).stream().filter(t -> t.kind() == Token.Kind.IDENTIFIER).map(Token::text).toList();
    }

    @Test
    void commentMarkersInsideLiteralsAreNotComments() {
        String src = "String a = \"// no\"; char c = '/'; String b = \"/* no */\"; // yes";
        assertEquals(List.of("// yes"), comments(src));
    }

    @Test
    void textBlocksWithEscapedQuotes() {
        String src = "String t = \"\"\"\n  /* no */ \\\"\"\" still inside\n  \"\"\"; /* yes */";
        assertEquals(List.of("/* yes */"), comments(src));
    }

    @Test
    void escapedQuotesInStringsAndChars() {
        String src = "String s = \"a\\\"b // no\"; char q = '\\''; int x; // yes";
        assertEquals(List.of("// yes"), comments(src));
        assertEquals(List.of("String", "s", "char", "q", "int", "x"), identifiers(src));
    }

    @Test
    void numbersDoNotLeakIdentifiers() {
        assertEquals(List.of("double", "d", "int", "h"), identifiers("double d = 1e-5 + 0x1p-3 + 2.5f; int h = 0xE-1;"));
    }

    @Test
    void tokensCoverTheWholeSource() {
        String src = "class A { /** doc */ int x = 1; }\n";
        StringBuilder sb = new StringBuilder();
        Lexer.lex(src).forEach(t -> sb.append(t.text()));
        assertEquals(src, sb.toString());
    }
}
