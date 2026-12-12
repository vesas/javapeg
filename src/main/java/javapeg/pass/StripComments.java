package javapeg.pass;

import java.util.ArrayList;
import java.util.List;

import javapeg.SourceFile;
import javapeg.edit.Change;
import javapeg.edit.Edit;
import javapeg.text.Text;
import javapeg.text.Token;
import javapeg.text.TokenIndex;

/** Quality 50: every comment goes, Javadoc and license headers included. */
public final class StripComments implements Pass {

    @Override
    public String name() {
        return "strip-comments";
    }

    @Override
    public String description() {
        return "comments and Javadoc";
    }

    @Override
    public int threshold() {
        return 50;
    }

    @Override
    public List<Change> plan(Workspace workspace, int quality) {
        List<Change> changes = new ArrayList<>();
        for (SourceFile file : workspace.files()) {
            TokenIndex index = workspace.tokens(file);
            List<Token> tokens = index.tokens();
            List<Edit> edits = new ArrayList<>();
            int k = 0;
            while (k < tokens.size()) {
                if (!tokens.get(k).isComment()) {
                    k++;
                    continue;
                }
                // A run of comments with only whitespace between them goes as one block, so that
                // "/* a */ /* b */" or a stack of // lines leaves no stray gaps behind.
                int start = tokens.get(k).start();
                int end = tokens.get(k).end();
                int j = k + 1;
                while (j < tokens.size()) {
                    Token t = tokens.get(j);
                    if (t.isComment()) {
                        end = t.end();
                    } else if (t.kind() != Token.Kind.WHITESPACE) {
                        break;
                    }
                    j++;
                }
                edits.add(Text.delete(file.path(), file.content(), start, end));
                k = j;
            }
            if (!edits.isEmpty()) {
                changes.add(new Change(file.path() + ": " + edits.size() + " comment blocks", edits));
            }
        }
        return changes;
    }
}
