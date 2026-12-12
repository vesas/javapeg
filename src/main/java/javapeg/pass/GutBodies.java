package javapeg.pass;

import com.sun.source.tree.BlockTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.ExpressionStatementTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.PrimitiveTypeTree;
import com.sun.source.tree.StatementTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreeScanner;

import java.util.ArrayList;
import java.util.List;

import javax.lang.model.element.Modifier;

import javapeg.edit.Change;
import javapeg.edit.Edit;
import javapeg.javac.FileContext;
import javapeg.text.Text;
import javapeg.text.Token;

/**
 * Quality 10: every method body becomes {@code return null;} (or 0, or false, or nothing).
 * Constructors keep only their {@code this(...)}/{@code super(...)} call, initializer blocks
 * go, and fields that were set there lose {@code final} so the class still compiles.
 */
public final class GutBodies implements Pass {

    @Override
    public String name() {
        return "gut-bodies";
    }

    @Override
    public String description() {
        return "method bodies become return null";
    }

    @Override
    public int threshold() {
        return 10;
    }

    @Override
    public List<Change> plan(Workspace workspace, int quality) {
        List<Change> changes = new ArrayList<>();
        for (FileContext f : workspace.parsed()) {
            new TreeScanner<Void, Void>() {
                @Override
                public Void visitClass(ClassTree ct, Void v) {
                    planClass(f, ct, changes);
                    return super.visitClass(ct, v);
                }
            }.scan(f.cu(), null);
        }
        return changes;
    }

    private void planClass(FileContext f, ClassTree ct, List<Change> changes) {
        boolean record = ct.getKind() == Tree.Kind.RECORD;
        List<String> components = new ArrayList<>();
        if (record) {
            for (Tree m : ct.getMembers()) {
                if (m instanceof VariableTree vt && !vt.getModifiers().getFlags().contains(Modifier.STATIC)) {
                    components.add(vt.getName().toString());
                }
            }
        }
        // Constructors, initializers and blank finals depend on each other, so they form one change.
        List<Edit> setup = new ArrayList<>();
        for (Tree member : ct.getMembers()) {
            if (!f.real(member)) continue;
            if (member instanceof MethodTree mt && mt.getBody() != null && f.real(mt.getBody())) {
                BlockTree body = mt.getBody();
                if (mt.getName().contentEquals("<init>")) {
                    String replacement = constructorBody(f, mt, record, components);
                    if (!replacement.equals(f.text(body))) {
                        setup.add(new Edit(f.path(), f.start(body), f.end(body), replacement));
                    }
                } else {
                    String value = defaultValue(mt.getReturnType());
                    String replacement = block(f, mt, value == null ? List.of() : List.of("return " + value + ";"));
                    if (!replacement.equals(f.text(body))) {
                        changes.add(Change.of(f.path() + ": " + ct.getSimpleName() + "." + mt.getName() + "()",
                                new Edit(f.path(), f.start(body), f.end(body), replacement)));
                    }
                }
            } else if (member instanceof BlockTree block) {
                setup.add(Text.delete(f.path(), f.content(), f.start(block), f.end(block)));
            } else if (member instanceof VariableTree vt && vt.getInitializer() == null
                    && vt.getModifiers().getFlags().contains(Modifier.FINAL)
                    && !(record && !vt.getModifiers().getFlags().contains(Modifier.STATIC))
                    && f.real(vt.getModifiers())) {
                Token fin = f.tokens().firstIdentifier("final", f.start(vt.getModifiers()), f.end(vt.getModifiers()));
                if (fin != null) {
                    setup.add(new Edit(f.path(), fin.start(), Text.skipHorizontalSpace(f.content(), fin.end()), ""));
                }
            }
        }
        if (!setup.isEmpty()) {
            changes.add(new Change(f.path() + ": constructors of " + ct.getSimpleName(), setup));
        }
    }

    private String constructorBody(FileContext f, MethodTree ctor, boolean record, List<String> components) {
        BlockTree body = ctor.getBody();
        if (record) {
            int from = f.real(ctor.getModifiers()) ? f.end(ctor.getModifiers()) : f.start(ctor);
            boolean compact = f.tokens().firstSymbol('(', from, f.start(body)) == null;
            if (compact) return block(f, ctor, List.of());
            List<String> params = ctor.getParameters().stream().map(p -> p.getName().toString()).toList();
            if (params.equals(components)) {
                return block(f, ctor, components.stream().map(c -> "this." + c + " = " + c + ";").toList());
            }
        }
        // Keep this(...) or super(...), and any statements before it (allowed since Java 25).
        List<StatementTree> statements = new ArrayList<>();
        for (StatementTree s : body.getStatements()) {
            if (f.real(s)) statements.add(s);
        }
        for (int k = 0; k < statements.size(); k++) {
            if (isConstructorCall(statements.get(k))) {
                String kept = f.content().substring(f.start(statements.get(0)), f.end(statements.get(k)));
                return block(f, ctor, List.of(kept));
            }
        }
        return block(f, ctor, List.of());
    }

    private static boolean isConstructorCall(StatementTree s) {
        if (!(s instanceof ExpressionStatementTree es)) return false;
        if (!(es.getExpression() instanceof MethodInvocationTree call)) return false;
        String name = call.getMethodSelect() instanceof IdentifierTree id ? id.getName().toString()
                : call.getMethodSelect() instanceof MemberSelectTree ms ? ms.getIdentifier().toString() : "";
        return name.equals("this") || name.equals("super");
    }

    /** The value a gutted method returns: null, 0 or false. Null for void. */
    static String defaultValue(Tree returnType) {
        if (returnType instanceof PrimitiveTypeTree p) {
            return switch (p.getPrimitiveTypeKind()) {
                case VOID -> null;
                case BOOLEAN -> "false";
                default -> "0";
            };
        }
        return "null";
    }

    /** A new body in the layout of the old one. */
    private static String block(FileContext f, MethodTree method, List<String> statements) {
        if (statements.isEmpty()) return "{}";
        BlockTree body = method.getBody();
        String original = f.text(body);
        if (original.indexOf('\n') < 0) return "{ " + String.join(" ", statements) + " }";
        String content = f.content();
        String sep = Text.lineSeparator(content);
        String indent = Text.indentAt(content, f.start(method));
        String inner = indent + Text.indentUnit(indent);
        List<? extends StatementTree> old = body.getStatements();
        if (!old.isEmpty() && f.real(old.get(0))) {
            String firstIndent = Text.indentAt(content, f.start(old.get(0)));
            if (firstIndent.length() > indent.length()) inner = firstIndent;
        }
        StringBuilder sb = new StringBuilder("{");
        for (String s : statements) {
            sb.append(sep).append(inner).append(s);
        }
        return sb.append(sep).append(indent).append('}').toString();
    }
}
