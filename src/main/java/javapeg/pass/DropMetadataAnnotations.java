package javapeg.pass;

import com.sun.source.tree.AnnotationTree;
import com.sun.source.util.TreeScanner;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javapeg.edit.Change;
import javapeg.javac.FileContext;
import javapeg.text.Text;

/**
 * Quality 70: drops annotations that only talk to the compiler or to readers, like the EXIF data
 * in a photo. Removing them can add warnings, never errors.
 */
public final class DropMetadataAnnotations implements Pass {

    private static final Set<String> METADATA = Set.of(
            "Override", "SuppressWarnings", "FunctionalInterface", "SafeVarargs", "Serial", "Deprecated");

    @Override
    public String name() {
        return "drop-annotations";
    }

    @Override
    public String description() {
        return "@Override, @SuppressWarnings and other metadata";
    }

    @Override
    public int threshold() {
        return 70;
    }

    @Override
    public List<Change> plan(Workspace workspace, int quality) {
        List<Change> changes = new ArrayList<>();
        for (FileContext f : workspace.parsed()) {
            new TreeScanner<Void, Void>() {
                @Override
                public Void visitAnnotation(AnnotationTree a, Void v) {
                    String type = a.getAnnotationType().toString();
                    String simple = type.substring(type.lastIndexOf('.') + 1);
                    if (METADATA.contains(simple) && f.real(a)) {
                        changes.add(Change.of(f.path() + ": @" + simple,
                                Text.delete(f.path(), f.content(), f.start(a), f.end(a))));
                    }
                    return null;
                }
            }.scan(f.cu(), null);
        }
        return changes;
    }
}
