package javapeg.pass;

import java.util.ArrayList;
import java.util.List;

import javapeg.SourceFile;
import javapeg.edit.Change;
import javapeg.edit.Edit;
import javapeg.text.Text;
import javapeg.text.Token;

/**
 * Quality 70: whitespace clean-up after the deleting passes. At most one blank line in a row,
 * none just inside braces, no trailing spaces. Only whitespace between tokens is touched, so
 * text blocks keep their content.
 */
public final class Tidy implements Pass {

    @Override
    public String name() {
        return "tidy";
    }

    @Override
    public String description() {
        return "blank lines and trailing spaces";
    }

    @Override
    public int threshold() {
        return 70;
    }

    @Override
    public List<Change> plan(Workspace workspace, int quality) {
        List<Change> changes = new ArrayList<>();
        for (SourceFile file : workspace.files()) {
            String sep = Text.lineSeparator(file.content());
            List<Token> tokens = workspace.tokens(file).tokens();
            List<Edit> edits = new ArrayList<>();
            for (int k = 0; k < tokens.size(); k++) {
                Token t = tokens.get(k);
                if (t.kind() != Token.Kind.WHITESPACE) continue;
                int newlines = (int) t.text().chars().filter(c -> c == '\n').count();
                Token prev = k > 0 ? tokens.get(k - 1) : null;
                Token next = k + 1 < tokens.size() ? tokens.get(k + 1) : null;
                int keep;
                if (prev == null) {
                    keep = 0;
                } else if (next == null) {
                    keep = 1;
                } else if (newlines == 0) {
                    continue;
                } else if (prev.isSymbol('{') || next.isSymbol('}')) {
                    keep = 1;
                } else {
                    keep = Math.min(newlines, 2);
                }
                String tail = next == null ? "" : t.text().substring(t.text().lastIndexOf('\n') + 1);
                String replacement = sep.repeat(keep) + tail;
                if (!replacement.equals(t.text())) {
                    edits.add(new Edit(file.path(), t.start(), t.end(), replacement));
                }
            }
            if (!edits.isEmpty()) changes.add(new Change(file.path() + ": whitespace", edits));
        }
        return changes;
    }
}
