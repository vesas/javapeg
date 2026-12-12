package javapeg.javac;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.Trees;

import javapeg.SourceFile;
import javapeg.text.Token;
import javapeg.text.TokenIndex;

/** One parsed file: its text, its javac tree and its tokens. */
public final class FileContext {

    private final SourceFile file;
    private final CompilationUnitTree cu;
    private final Trees trees;
    private final SourcePositions positions;
    private TokenIndex tokens;

    FileContext(SourceFile file, CompilationUnitTree cu, Trees trees) {
        this.file = file;
        this.cu = cu;
        this.trees = trees;
        this.positions = trees.getSourcePositions();
    }

    public SourceFile file() {
        return file;
    }

    public String path() {
        return file.path();
    }

    public String content() {
        return file.content();
    }

    public CompilationUnitTree cu() {
        return cu;
    }

    public Trees trees() {
        return trees;
    }

    public TokenIndex tokens() {
        if (tokens == null) tokens = new TokenIndex(file.content());
        return tokens;
    }

    public int start(Tree t) {
        return (int) positions.getStartPosition(cu, t);
    }

    public int end(Tree t) {
        return (int) positions.getEndPosition(cu, t);
    }

    /** True if the tree is in the source text. javac also adds trees of its own, which are not. */
    public boolean real(Tree t) {
        if (t == null) return false;
        int s = start(t);
        int e = end(t);
        return s >= 0 && e >= s && e <= file.content().length();
    }

    public String text(Tree t) {
        return file.content().substring(start(t), end(t));
    }

    /** Where the name of a variable declaration starts, or -1. */
    public int nameStart(VariableTree v) {
        if (!real(v)) return -1;
        int lower = start(v);
        Tree type = v.getType();
        if (type != null && end(type) > lower) {
            lower = end(type);
        } else if (real(v.getModifiers()) && end(v.getModifiers()) > lower) {
            lower = end(v.getModifiers());
        }
        int upper = v.getInitializer() != null && real(v.getInitializer()) ? start(v.getInitializer()) : end(v);
        // The last match: in "int x = y(), y;" the second declarator's range also holds the call to y().
        Token t = tokens().lastIdentifier(v.getName().toString(), lower, upper);
        return t == null ? -1 : t.start();
    }

    /** Where the name of a method declaration starts, or -1. */
    public int nameStart(MethodTree m) {
        if (!real(m)) return -1;
        int lower = start(m);
        if (m.getReturnType() != null && end(m.getReturnType()) > lower) lower = end(m.getReturnType());
        int upper = m.getBody() != null && real(m.getBody()) ? start(m.getBody()) : end(m);
        Token t = tokens().firstIdentifier(m.getName().toString(), lower, upper);
        return t == null ? -1 : t.start();
    }
}
