package javapeg.pass;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreeScanner;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.lang.model.element.Modifier;

import javapeg.edit.Change;
import javapeg.javac.FileContext;
import javapeg.text.Text;

/**
 * Removes private members whose name no longer appears anywhere else in the file.
 * At quality 50 this only removes logger fields left over after the logging is gone.
 * At quality 30 and below it removes every unused private field, method and nested class.
 */
public final class RemoveDeadMembers implements Pass {

    @Override
    public String name() {
        return "remove-dead-code";
    }

    @Override
    public String description() {
        return "unused private members (only loggers above 30)";
    }

    @Override
    public int threshold() {
        return 50;
    }

    @Override
    public boolean repeatUntilStable() {
        return true;
    }

    @Override
    public List<Change> plan(Workspace workspace, int quality) {
        boolean everything = quality <= 30;
        List<Change> changes = new ArrayList<>();
        for (FileContext f : workspace.parsed()) {
            new TreeScanner<Void, Void>() {
                @Override
                public Void visitClass(ClassTree ct, Void v) {
                    planClass(f, ct, everything, changes);
                    return super.visitClass(ct, v);
                }
            }.scan(f.cu(), null);
        }
        return changes;
    }

    private void planClass(FileContext f, ClassTree ct, boolean everything, List<Change> changes) {
        boolean record = ct.getKind() == Tree.Kind.RECORD;
        // "private int a, b;" is two trees over one stretch of text. Leave those alone.
        Map<Integer, Integer> fieldsStartingAt = new HashMap<>();
        for (Tree m : ct.getMembers()) {
            if (m instanceof VariableTree && f.real(m)) fieldsStartingAt.merge(f.start(m), 1, Integer::sum);
        }
        for (Tree member : ct.getMembers()) {
            if (!f.real(member)) continue;
            String name = null;
            if (member instanceof VariableTree vt && isPrivate(vt.getModifiers())) {
                boolean component = record && !vt.getModifiers().getFlags().contains(Modifier.STATIC);
                boolean shared = fieldsStartingAt.get(f.start(vt)) > 1;
                if (!component && !shared && (everything || isLogger(vt))) name = vt.getName().toString();
            } else if (everything && member instanceof MethodTree mt && isPrivate(mt.getModifiers())
                    && !mt.getName().contentEquals("<init>")) {
                name = mt.getName().toString();
            } else if (everything && member instanceof ClassTree nested && isPrivate(nested.getModifiers())) {
                name = nested.getSimpleName().toString();
            }
            if (name == null || name.isEmpty() || RenamePrivateMembers.SERIAL.contains(name)) continue;
            if (!f.tokens().usedOutside(name, f.start(member), f.end(member))) {
                changes.add(Change.of(f.path() + ": " + ct.getSimpleName() + "." + name,
                        Text.delete(f.path(), f.content(), f.start(member), f.end(member))));
            }
        }
    }

    private static boolean isPrivate(ModifiersTree mods) {
        return mods.getFlags().contains(Modifier.PRIVATE);
    }

    private static boolean isLogger(VariableTree vt) {
        String type = vt.getType() == null ? "" : vt.getType().toString();
        return type.endsWith("Logger") || type.equals("Log") || type.endsWith(".Log");
    }
}
