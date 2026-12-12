package javapeg.pass;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;

import javapeg.edit.Change;
import javapeg.edit.Edit;
import javapeg.javac.FileContext;

/**
 * Quality 90: local variables, parameters, lambda parameters, catch parameters and pattern
 * variables get one- or two-letter names. javac resolves every use, so only the right ones change.
 */
public final class RenameLocals implements Pass {

    private static final Set<ElementKind> LOCAL = EnumSet.of(
            ElementKind.LOCAL_VARIABLE, ElementKind.PARAMETER, ElementKind.EXCEPTION_PARAMETER,
            ElementKind.RESOURCE_VARIABLE, ElementKind.BINDING_VARIABLE);

    @Override
    public String name() {
        return "rename-locals";
    }

    @Override
    public String description() {
        return "short names for locals and parameters";
    }

    @Override
    public int threshold() {
        return 90;
    }

    @Override
    public List<Change> plan(Workspace workspace, int quality) {
        List<Change> changes = new ArrayList<>();
        for (FileContext f : workspace.attributed()) {
            changes.addAll(planFile(f));
        }
        return changes;
    }

    private List<Change> planFile(FileContext f) {
        Set<String> taken = f.tokens().identifierNames();
        Map<Element, String> newNames = new HashMap<>();
        Map<Element, List<Edit>> edits = new LinkedHashMap<>();
        Map<Element, String> oldNames = new HashMap<>();

        new TreePathScanner<Void, Void>() {
            NameGenerator names = new NameGenerator(taken);
            int depth;

            @Override
            public Void visitClass(ClassTree ct, Void v) {
                for (Tree member : ct.getMembers()) {
                    boolean code = !(member instanceof ClassTree);
                    // Each method of a class gets its own a, b, c... Code nested inside a method
                    // (lambdas, local and anonymous classes) shares the method's names, so an
                    // inner name never hides an outer one.
                    if (code && depth == 0) names = new NameGenerator(taken);
                    if (code) depth++;
                    scan(member, v);
                    if (code) depth--;
                }
                return null;
            }

            @Override
            public Void visitVariable(VariableTree vt, Void v) {
                Element el = f.trees().getElement(getCurrentPath());
                if (el != null && LOCAL.contains(el.getKind()) && renamable(vt)) {
                    int pos = f.nameStart(vt);
                    if (pos >= 0) {
                        String newName = names.next();
                        String oldName = vt.getName().toString();
                        newNames.put(el, newName);
                        oldNames.put(el, oldName);
                        edits.computeIfAbsent(el, k -> new ArrayList<>())
                                .add(new Edit(f.path(), pos, pos + oldName.length(), newName));
                    }
                }
                return super.visitVariable(vt, v);
            }

            private boolean renamable(VariableTree vt) {
                String name = vt.getName().toString();
                if (name.isEmpty() || name.equals("_") || !f.real(vt)) return false;
                // A record's canonical constructor must use the component names, so leave
                // record constructors alone.
                TreePath parent = getCurrentPath().getParentPath();
                if (parent.getLeaf() instanceof MethodTree m && m.getName().contentEquals("<init>")) {
                    return parent.getParentPath().getLeaf().getKind() != Tree.Kind.RECORD;
                }
                return true;
            }
        }.scan(f.cu(), null);

        new TreePathScanner<Void, Void>() {
            @Override
            public Void visitIdentifier(IdentifierTree id, Void v) {
                Element el = f.trees().getElement(getCurrentPath());
                String newName = el == null ? null : newNames.get(el);
                if (newName != null && f.real(id) && id.getName().contentEquals(oldNames.get(el))) {
                    int s = f.start(id);
                    edits.get(el).add(new Edit(f.path(), s, s + id.getName().length(), newName));
                }
                return null;
            }
        }.scan(f.cu(), null);

        List<Change> changes = new ArrayList<>();
        edits.forEach((el, list) -> changes.add(new Change(
                f.path() + ": " + oldNames.get(el) + " -> " + newNames.get(el), list)));
        return changes;
    }
}
