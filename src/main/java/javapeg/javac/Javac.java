package javapeg.javac;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.Trees;

import java.io.Writer;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import javapeg.SourceFile;

/** Runs the JDK's own compiler on in-memory sources. Nothing is written to disk. */
public final class Javac {

    private static final List<String> BASE_OPTIONS = List.of(
            "-proc:none",
            "-Xlint:none",
            "-nowarn",
            "-Xmaxerrs", "100000",
            // Keep checking (definite assignment, missing returns) even after an error, so error
            // counts compare fairly when the input itself does not compile.
            "-XDshould-stop.ifError=FLOW");

    private static StandardJavaFileManager fileManager;

    private Javac() {
    }

    public record Analysis(List<FileContext> files, List<Diagnostic<? extends JavaFileObject>> errors) {
        public int errorCount() {
            return errors.size();
        }
    }

    /**
     * Parses the sources. With {@code attribute}, also resolves every name and checks the code,
     * which is what compiling does short of writing class files.
     */
    public static Analysis run(List<SourceFile> sources, List<String> options, boolean attribute) {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("javapeg needs a JDK. This Java runtime has no compiler.");
        }
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        // javac wraps the file objects it is given, so match them by URI.
        Map<URI, SourceFile> byUri = new HashMap<>();
        List<JavaFileObject> objects = new ArrayList<>();
        for (SourceFile f : sources) {
            JavaFileObject o = new MemorySource(f);
            byUri.put(o.toUri(), f);
            objects.add(o);
        }
        List<String> allOptions = new ArrayList<>(BASE_OPTIONS);
        allOptions.addAll(options);
        JavacTask task = (JavacTask) compiler.getTask(
                Writer.nullWriter(), fileManager(compiler), diagnostics, allOptions, null, objects);
        Iterable<? extends CompilationUnitTree> units;
        try {
            units = task.parse();
            if (attribute) task.analyze();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        Trees trees = Trees.instance(task);
        List<FileContext> files = new ArrayList<>();
        for (CompilationUnitTree cu : units) {
            files.add(new FileContext(byUri.get(cu.getSourceFile().toUri()), cu, trees));
        }
        List<Diagnostic<? extends JavaFileObject>> errors = new ArrayList<>();
        for (Diagnostic<? extends JavaFileObject> d : diagnostics.getDiagnostics()) {
            if (d.getKind() == Diagnostic.Kind.ERROR) errors.add(d);
        }
        return new Analysis(files, errors);
    }

    /** The number of compile errors in the sources. */
    public static int errorCount(List<SourceFile> sources, List<String> options) {
        return run(sources, options, true).errorCount();
    }

    private static synchronized StandardJavaFileManager fileManager(JavaCompiler compiler) {
        if (fileManager == null) {
            fileManager = compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8);
        }
        return fileManager;
    }

    private static final class MemorySource extends SimpleJavaFileObject {
        private final SourceFile file;

        MemorySource(SourceFile file) {
            super(uri(file.path()), Kind.SOURCE);
            this.file = file;
        }

        @Override
        public CharSequence getCharContent(boolean ignoreEncodingErrors) {
            return file.content();
        }
    }

    private static URI uri(String path) {
        try {
            return new URI("mem", null, "/" + path, null);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("Bad path: " + path, e);
        }
    }
}
