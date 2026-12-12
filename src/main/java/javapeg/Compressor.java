package javapeg;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.TreeScanner;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.lang.model.element.Modifier;

import javapeg.edit.Change;
import javapeg.edit.Edits;
import javapeg.javac.FileContext;
import javapeg.javac.Javac;
import javapeg.pass.DropMetadataAnnotations;
import javapeg.pass.GutBodies;
import javapeg.pass.Pass;
import javapeg.pass.RemoveDeadMembers;
import javapeg.pass.RemoveUnusedImports;
import javapeg.pass.RenameLocals;
import javapeg.pass.RenamePrivateMembers;
import javapeg.pass.StripComments;
import javapeg.pass.StripLogging;
import javapeg.pass.Tidy;
import javapeg.pass.Workspace;
import javapeg.text.Text;

/**
 * Runs the passes for a quality level, in order. After each pass the result is compiled. If a
 * pass broke the build, the compressor splits its changes in halves until it has found the ones
 * that broke it, and drops only those. So the output compiles whenever the input did.
 */
public final class Compressor {

    /**
     * In the order they run, which is not the order of their thresholds. Logging is found by the
     * logger's name, so it goes before any renaming. Gutting goes before renaming, which then has
     * less to do. Dead-code removal goes after renaming: each renamed member has a name nothing
     * else in the file uses, so "the name appears nowhere else" then means "nothing uses it".
     */
    public static final List<Pass> PASSES = List.of(
            new StripLogging(),
            new StripComments(),
            new DropMetadataAnnotations(),
            new GutBodies(),
            new RenameLocals(),
            new RenamePrivateMembers(),
            new RemoveDeadMembers(),
            new RemoveUnusedImports(),
            new Tidy());

    public static final int MIN_QUALITY = 1;
    public static final int MAX_QUALITY = 100;

    public record Options(int quality, List<String> javacOptions, boolean verify) {
        public Options {
            if (quality < MIN_QUALITY || quality > MAX_QUALITY) {
                throw new IllegalArgumentException("quality must be between 1 and 100, got " + quality);
            }
            javacOptions = List.copyOf(javacOptions);
        }
    }

    /** What one pass did: changes kept, and changes dropped because they broke the build. */
    public record Step(String pass, int applied, int rejected, List<String> rejectedLabels) {
    }

    /**
     * @param errorsBefore compile errors in the input, or -1 if not checked
     * @param errorsAfter  compile errors in the output, or -1 if not checked
     */
    public record Result(List<SourceFile> files, List<Step> steps, int errorsBefore, int errorsAfter) {
        public int rejected() {
            return steps.stream().mapToInt(Step::rejected).sum();
        }
    }

    private final Options options;

    public Compressor(Options options) {
        this.options = options;
    }

    public Result compress(List<SourceFile> input) {
        int before = options.verify() ? errors(input) : -1;
        if (options.quality() <= 1) {
            List<SourceFile> single = singleClass(input);
            int after = options.verify() ? errors(single) : -1;
            return new Result(single, List.of(new Step("single-class", 1, 0, List.of())), before, after);
        }
        List<SourceFile> current = input;
        int budget = before;
        List<Step> steps = new ArrayList<>();
        for (Pass pass : PASSES) {
            if (options.quality() > pass.threshold()) continue;
            int applied = 0;
            List<String> rejectedLabels = new ArrayList<>();
            Set<String> rejectedSoFar = new HashSet<>();
            for (int round = 0; round < 10; round++) {
                // A repeated pass proposes its rejected changes again. Do not retry them.
                List<Change> changes = new ArrayList<>();
                for (Change c : pass.plan(new Workspace(current, options.javacOptions()), options.quality())) {
                    if (!rejectedSoFar.contains(c.label())) changes.add(c);
                }
                if (changes.isEmpty()) break;
                List<Change> accepted;
                if (options.verify()) {
                    Selection s = select(current, changes, budget);
                    accepted = s.accepted();
                    budget = s.errors();
                    for (Change c : s.rejected()) {
                        rejectedLabels.add(c.label());
                        rejectedSoFar.add(c.label());
                    }
                } else {
                    accepted = changes;
                }
                applied += accepted.size();
                current = Edits.apply(current, accepted);
                if (accepted.isEmpty() || !pass.repeatUntilStable()) break;
            }
            steps.add(new Step(pass.name(), applied, rejectedLabels.size(), rejectedLabels));
        }
        return new Result(current, steps, before, options.verify() ? budget : -1);
    }

    private record Selection(List<Change> accepted, List<Change> rejected, int errors) {
    }

    /** Keeps as many changes as possible without adding compile errors. */
    private Selection select(List<SourceFile> base, List<Change> changes, int budget) {
        List<Change> accepted = new ArrayList<>();
        List<Change> rejected = new ArrayList<>();
        int[] errors = {budget};
        search(base, changes, accepted, rejected, budget, errors);
        return new Selection(accepted, rejected, errors[0]);
    }

    private void search(List<SourceFile> base, List<Change> candidates, List<Change> accepted,
                        List<Change> rejected, int budget, int[] errors) {
        List<Change> trial = new ArrayList<>(accepted);
        trial.addAll(candidates);
        int e = errors(Edits.apply(base, trial));
        if (e <= budget) {
            accepted.addAll(candidates);
            errors[0] = e;
            return;
        }
        if (candidates.size() == 1) {
            rejected.add(candidates.get(0));
            return;
        }
        int mid = candidates.size() / 2;
        search(base, candidates.subList(0, mid), accepted, rejected, budget, errors);
        search(base, candidates.subList(mid, candidates.size()), accepted, rejected, budget, errors);
    }

    private int errors(List<SourceFile> files) {
        return Javac.errorCount(files, options.javacOptions());
    }

    /**
     * Quality 1: one class that compiles and does nothing. It keeps the package and the name of
     * the main class, or of the first class if there is no main method.
     */
    List<SourceFile> singleClass(List<SourceFile> input) {
        List<FileContext> files = new ArrayList<>(Javac.run(input, options.javacOptions(), false).files());
        files.sort(Comparator.comparing(FileContext::path));
        FileContext chosen = null;
        for (FileContext f : files) {
            if (hasMain(f)) {
                chosen = f;
                break;
            }
        }
        if (chosen == null) {
            chosen = files.stream().filter(f -> topLevelClass(f) != null).findFirst().orElse(null);
        }
        if (chosen == null) {
            return List.of(new SourceFile("Main.java", "public class Main {\n}\n"));
        }
        ClassTree type = topLevelClass(chosen);
        String sep = Text.lineSeparator(chosen.content());
        StringBuilder sb = new StringBuilder();
        if (chosen.cu().getPackageName() != null) {
            sb.append("package ").append(chosen.cu().getPackageName()).append(';').append(sep).append(sep);
        }
        if (type.getModifiers().getFlags().contains(Modifier.PUBLIC)) sb.append("public ");
        sb.append("class ").append(type.getSimpleName()).append(" {").append(sep).append('}').append(sep);
        return List.of(chosen.file().withContent(sb.toString()));
    }

    private static ClassTree topLevelClass(FileContext f) {
        ClassTree first = null;
        for (Tree t : f.cu().getTypeDecls()) {
            if (t instanceof ClassTree ct) {
                if (ct.getModifiers().getFlags().contains(Modifier.PUBLIC)) return ct;
                if (first == null) first = ct;
            }
        }
        return first;
    }

    private static boolean hasMain(FileContext f) {
        boolean[] found = {false};
        new TreeScanner<Void, Void>() {
            @Override
            public Void visitMethod(MethodTree m, Void v) {
                if (m.getName().contentEquals("main")) found[0] = true;
                return null;
            }
        }.scan(f.cu(), null);
        return found[0];
    }
}
