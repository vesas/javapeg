package javapeg.pass;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.lang.model.element.Element;
import javax.lang.model.element.Modifier;

import javapeg.edit.Change;
import javapeg.edit.Edit;
import javapeg.javac.FileContext;

/**
 * Quality 80: private fields and private methods get short names. Private members can only be
 * used inside the file, so no other file needs to change.
 */
public final class RenamePrivateMembers implements Pass {

    /** Names that serialization looks up by reflection. */
    static final Set<String> SERIAL = Set.of(
            "serialVersionUID", "serialPersistentFields", "writeObject", "readObject",
            "readObjectNoData", "writeReplace", "readResolve");

    @Override
    public String name() {
        return "rename-private";
    }

    @Override
    public String description() {
        return "short names for private fields and methods";
    }

    @Override
    public int threshold() {
        return 80;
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
        NameGenerator names = new NameGenerator(f.tokens().identifierNames());
        Map<Element, String> newNames = new HashMap<>();
        Map<Element, String> oldNames = new HashMap<>();
        Map<Element, List<Edit>> edits = new LinkedHashMap<>();

        new TreePathScanner<Void, Void>() {
            @Override
            public Void visitClass(ClassTree ct, Void v) {
                boolean record = ct.getKind() == Tree.Kind.RECORD;
                for (Tree member : ct.getMembers()) {
                    if (!f.real(member)) continue;
                    int pos = -1;
                    String oldName = null;
                    if (member instanceof VariableTree vt && eligible(vt.getModifiers())) {
                        boolean component = record && !vt.getModifiers().getFlags().contains(Modifier.STATIC);
                        if (!component) {
                            oldName = vt.getName().toString();
                            pos = f.nameStart(vt);
                        }
                    } else if (member instanceof MethodTree mt && eligible(mt.getModifiers())
                            && !mt.getName().contentEquals("<init>")) {
                        oldName = mt.getName().toString();
                        pos = f.nameStart(mt);
                    }
                    if (pos < 0 || SERIAL.contains(oldName)) continue;
                    Element el = f.trees().getElement(new TreePath(getCurrentPath(), member));
                    if (el == null) continue;
                    String newName = names.next();
                    newNames.put(el, newName);
                    oldNames.put(el, oldName);
                    edits.computeIfAbsent(el, k -> new ArrayList<>())
                            .add(new Edit(f.path(), pos, pos + oldName.length(), newName));
                }
                return super.visitClass(ct, v);
            }

            /** Private, and no annotations: frameworks often find annotated members by name. */
            private boolean eligible(ModifiersTree mods) {
                return mods.getFlags().contains(Modifier.PRIVATE) && mods.getAnnotations().isEmpty();
            }
        }.scan(f.cu(), null);

        new TreePathScanner<Void, Void>() {
            @Override
            public Void visitIdentifier(IdentifierTree id, Void v) {
                if (f.real(id)) rename(f.start(id), id.getName().toString());
                return null;
            }

            @Override
            public Void visitMemberSelect(MemberSelectTree ms, Void v) {
                if (f.real(ms)) {
                    String name = ms.getIdentifier().toString();
                    rename(f.end(ms) - name.length(), name);
                }
                return super.visitMemberSelect(ms, v);
            }

            @Override
            public Void visitMemberReference(MemberReferenceTree mr, Void v) {
                if (f.real(mr)) {
                    String name = mr.getName().toString();
                    rename(f.end(mr) - name.length(), name);
                }
                return super.visitMemberReference(mr, v);
            }

            private void rename(int pos, String name) {
                Element el = f.trees().getElement(getCurrentPath());
                String newName = el == null ? null : newNames.get(el);
                if (newName == null || !name.equals(oldNames.get(el))) return;
                if (!f.content().startsWith(name, pos)) return;
                edits.get(el).add(new Edit(f.path(), pos, pos + name.length(), newName));
            }
        }.scan(f.cu(), null);

        List<Change> changes = new ArrayList<>();
        edits.forEach((el, list) -> changes.add(new Change(
                f.path() + ": " + oldNames.get(el) + " -> " + newNames.get(el), list)));
        return changes;
    }
}
