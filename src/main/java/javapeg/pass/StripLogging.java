package javapeg.pass;

import com.sun.source.tree.BlockTree;
import com.sun.source.tree.CaseTree;
import com.sun.source.tree.ExpressionStatementTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.TreePathScanner;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import javapeg.edit.Change;
import javapeg.edit.Edit;
import javapeg.javac.FileContext;
import javapeg.text.Text;

/**
 * Quality 50: logging calls, {@code System.out}/{@code System.err} prints and
 * {@code printStackTrace()} go. Statements are recognised by shape, so no logging library has to
 * be on the classpath.
 */
public final class StripLogging implements Pass {

    private static final Pattern LOGGER_NAME = Pattern.compile("(?i)_?log|.*logger");

    private static final Set<String> LOG_METHODS = Set.of(
            "trace", "debug", "info", "warn", "warning", "error", "fatal", "severe", "fine", "finer",
            "finest", "config", "log", "logp", "logrb", "entering", "exiting", "throwing");

    private static final Set<String> LOGGER_FACTORIES = Set.of(
            "getLogger", "getLog", "getAnonymousLogger", "getGlobal");

    /** Calls that return nothing, so a lambda made of one can become {@code {}}. */
    private static final Set<String> VOID_CALLS = Set.of(
            "trace", "debug", "info", "warn", "warning", "error", "fatal", "severe", "fine", "finer",
            "finest", "config", "print", "println", "printStackTrace");

    @Override
    public String name() {
        return "strip-logging";
    }

    @Override
    public String description() {
        return "logging and print statements";
    }

    @Override
    public int threshold() {
        return 50;
    }

    @Override
    public List<Change> plan(Workspace workspace, int quality) {
        List<Change> changes = new ArrayList<>();
        for (FileContext f : workspace.parsed()) {
            new TreePathScanner<Void, Void>() {
                @Override
                public Void visitExpressionStatement(ExpressionStatementTree es, Void v) {
                    if (isLogging(es.getExpression()) && f.real(es)) {
                        Tree parent = getCurrentPath().getParentPath().getLeaf();
                        boolean inList = parent instanceof BlockTree
                                || (parent instanceof CaseTree ct && ct.getCaseKind() == CaseTree.CaseKind.STATEMENT);
                        // As the body of an if, a loop or a "case ->", the statement must be
                        // replaced by something, so it becomes an empty block.
                        Edit edit = inList
                                ? Text.delete(f.path(), f.content(), f.start(es), f.end(es))
                                : new Edit(f.path(), f.start(es), f.end(es), "{}");
                        changes.add(Change.of(f.path() + ": " + f.text(es), edit));
                        return null;
                    }
                    return super.visitExpressionStatement(es, v);
                }

                @Override
                public Void visitLambdaExpression(LambdaExpressionTree lambda, Void v) {
                    Tree body = lambda.getBody();
                    if (lambda.getBodyKind() == LambdaExpressionTree.BodyKind.EXPRESSION
                            && body instanceof MethodInvocationTree call
                            && isLogging(call) && VOID_CALLS.contains(methodName(call)) && f.real(body)) {
                        changes.add(Change.of(f.path() + ": " + f.text(body),
                                new Edit(f.path(), f.start(body), f.end(body), "{}")));
                        return null;
                    }
                    return super.visitLambdaExpression(lambda, v);
                }
            }.scan(f.cu(), null);
        }
        return changes;
    }

    static boolean isLogging(ExpressionTree e) {
        if (!(e instanceof MethodInvocationTree call)) return false;
        if (!(call.getMethodSelect() instanceof MemberSelectTree select)) return false;
        String method = select.getIdentifier().toString();
        ExpressionTree receiver = select.getExpression();
        if (method.equals("printStackTrace")) return true;
        if (method.equals("dumpStack") && receiver.toString().equals("Thread")) return true;
        if (isStandardStream(receiver)) return true;
        if (isLogger(receiver)) return LOG_METHODS.contains(method) || method.startsWith("at");
        // Fluent APIs: log.atInfo().setMessage(...).log()
        return receiver instanceof MethodInvocationTree inner && isLogging(inner);
    }

    private static boolean isStandardStream(ExpressionTree e) {
        String s = e.toString();
        return s.equals("System.out") || s.equals("System.err")
                || s.equals("java.lang.System.out") || s.equals("java.lang.System.err");
    }

    private static boolean isLogger(ExpressionTree e) {
        if (e instanceof IdentifierTree id) return LOGGER_NAME.matcher(id.getName()).matches();
        if (e instanceof MemberSelectTree ms) return LOGGER_NAME.matcher(ms.getIdentifier()).matches();
        if (e instanceof MethodInvocationTree mi) return LOGGER_FACTORIES.contains(methodName(mi));
        if (e instanceof ParenthesizedTree p) return isLogger(p.getExpression());
        return false;
    }

    private static String methodName(MethodInvocationTree call) {
        ExpressionTree select = call.getMethodSelect();
        if (select instanceof MemberSelectTree ms) return ms.getIdentifier().toString();
        if (select instanceof IdentifierTree id) return id.getName().toString();
        return "";
    }
}
