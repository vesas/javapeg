package javapeg.pass;

import com.sun.source.tree.ImportTree;
import com.sun.source.tree.Tree;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javapeg.edit.Change;
import javapeg.javac.FileContext;
import javapeg.text.Text;
import javapeg.text.Token;

/** Quality 50: imports whose name no longer appears in the code. Wildcard imports stay. */
public final class RemoveUnusedImports implements Pass {

    @Override
    public String name() {
        return "remove-imports";
    }

    @Override
    public String description() {
        return "imports nothing uses any more";
    }

    @Override
    public int threshold() {
        return 50;
    }

    @Override
    public List<Change> plan(Workspace workspace, int quality) {
        List<Change> changes = new ArrayList<>();
        for (FileContext f : workspace.parsed()) {
            List<Tree> header = new ArrayList<>(f.cu().getImports());
            if (f.cu().getPackage() != null) header.add(f.cu().getPackage());
            Set<String> used = new HashSet<>();
            for (Token t : f.tokens().tokens()) {
                if (t.kind() == Token.Kind.IDENTIFIER && !inside(f, header, t.start())) used.add(t.text());
            }
            for (ImportTree imp : f.cu().getImports()) {
                if (!f.real(imp) || isModuleImport(f, imp)) continue;
                String name = imp.getQualifiedIdentifier().toString();
                String simple = name.substring(name.lastIndexOf('.') + 1);
                if (simple.equals("*") || used.contains(simple)) continue;
                changes.add(Change.of(f.path() + ": import " + name,
                        Text.delete(f.path(), f.content(), f.start(imp), f.end(imp))));
            }
        }
        return changes;
    }

    private static boolean inside(FileContext f, List<Tree> trees, int pos) {
        for (Tree t : trees) {
            if (f.real(t) && pos >= f.start(t) && pos < f.end(t)) return true;
        }
        return false;
    }

    /** "import module java.base;" (Java 25) names a module, not a type. */
    private static boolean isModuleImport(FileContext f, ImportTree imp) {
        List<Token> tokens = f.tokens().significant(f.start(imp), f.end(imp));
        return tokens.size() > 2 && tokens.get(1).isIdentifier("module")
                && tokens.get(2).kind() == Token.Kind.IDENTIFIER;
    }
}
