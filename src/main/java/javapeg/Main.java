package javapeg;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import javapeg.pass.Pass;

/** Command line entry point. */
public final class Main {

    private static final String USAGE = """
            javapeg - lossy compression for Java source code

            Usage: javapeg [options] <File.java | source-dir>

            Options:
              -q, --quality N        1..100, default 75. Lower loses more.
              -o, --output PATH      Output file or directory. A single file goes to stdout without it.
              -cp, --classpath CP    Classpath for the compile check
                  --release N        Java release for the compile check (passed to javac)
                  --no-verify        Skip the compile checks
                  --levels           List the quality levels and exit
              -h, --help             Show this help

            The output compiles at every quality level. Each pass is compiled, and any change
            that breaks the build is found and left out.
            """;

    private Main() {
    }

    public static void main(String[] args) {
        try {
            System.exit(run(args, System.err));
        } catch (UncheckedIOException e) {
            System.err.println("javapeg: " + e.getCause().getMessage());
            System.exit(2);
        }
    }

    static int run(String[] args, PrintStream err) {
        int quality = 75;
        String output = null;
        boolean verify = true;
        List<String> javacOptions = new ArrayList<>();
        List<String> inputs = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            String value = null;
            int eq = a.indexOf('=');
            if (a.startsWith("--") && eq > 0) {
                value = a.substring(eq + 1);
                a = a.substring(0, eq);
            }
            switch (a) {
                case "-h", "--help" -> {
                    err.print(USAGE);
                    return 0;
                }
                case "--levels" -> {
                    printLevels(err);
                    return 0;
                }
                case "--no-verify" -> verify = false;
                case "-q", "--quality", "-o", "--output", "-cp", "--classpath", "--class-path", "--release" -> {
                    if (value == null) {
                        if (i + 1 >= args.length) return usageError(err, "missing value for " + a);
                        value = args[++i];
                    }
                    switch (a) {
                        case "-q", "--quality" -> {
                            try {
                                quality = Integer.parseInt(value);
                            } catch (NumberFormatException e) {
                                return usageError(err, "quality must be a number: " + value);
                            }
                            if (quality < Compressor.MIN_QUALITY || quality > Compressor.MAX_QUALITY) {
                                return usageError(err, "quality must be between 1 and 100");
                            }
                        }
                        case "-o", "--output" -> output = value;
                        case "--release" -> javacOptions.addAll(List.of("--release", value));
                        default -> javacOptions.addAll(List.of("-classpath", value));
                    }
                }
                default -> {
                    if (a.startsWith("-")) return usageError(err, "unknown option " + a);
                    inputs.add(a);
                }
            }
        }
        if (inputs.size() != 1) return usageError(err, "give one .java file or one source directory");

        Path input = Path.of(inputs.get(0));
        if (!Files.exists(input)) return usageError(err, "not found: " + input);
        boolean directory = Files.isDirectory(input);
        if (directory && output == null) return usageError(err, "a directory needs -o <output-dir>");
        if (output != null && Path.of(output).toAbsolutePath().normalize().equals(input.toAbsolutePath().normalize())) {
            return usageError(err, "output must not overwrite the input");
        }

        List<SourceFile> sources = directory ? readTree(input) : List.of(read(input, input.getFileName().toString()));
        if (sources.isEmpty()) return usageError(err, "no .java files in " + input);

        Compressor.Result result = new Compressor(new Compressor.Options(quality, javacOptions, verify)).compress(sources);

        if (directory) {
            Path outDir = Path.of(output);
            for (SourceFile f : result.files()) write(outDir.resolve(f.path()), f.content());
        } else if (output != null) {
            Path out = Path.of(output);
            if (Files.isDirectory(out)) out = out.resolve(result.files().get(0).fileName());
            write(out, result.files().get(0).content());
        } else {
            byte[] bytes = result.files().get(0).content().getBytes(StandardCharsets.UTF_8);
            System.out.write(bytes, 0, bytes.length);
            System.out.flush();
        }
        report(err, quality, sources, result);
        return 0;
    }

    private static void report(PrintStream err, int quality, List<SourceFile> in, Compressor.Result result) {
        long before = bytes(in);
        long after = bytes(result.files());
        err.printf(Locale.ROOT, "javapeg q=%d: %d file%s, %,d -> %,d bytes (%.1f%%)%n", quality, in.size(),
                in.size() == 1 ? "" : "s", before, after, before == 0 ? 0.0 : 100.0 * after / before);
        for (Compressor.Step s : result.steps()) {
            err.printf("  %-18s %5d change%s%s%n", s.pass(), s.applied(), s.applied() == 1 ? " " : "s",
                    s.rejected() == 0 ? "" : ", " + s.rejected() + " dropped (broke the build)");
        }
        if (result.errorsAfter() < 0) {
            err.println("  compile check skipped");
        } else if (result.errorsBefore() == 0) {
            err.println("  output compiles");
        } else {
            err.printf(Locale.ROOT, "  input had %d compile error%s (missing --classpath?); output has %d%n",
                    result.errorsBefore(), result.errorsBefore() == 1 ? "" : "s", result.errorsAfter());
        }
    }

    private static void printLevels(PrintStream err) {
        record Level(int quality, String name, String description) {
        }
        List<Level> levels = new ArrayList<>();
        levels.add(new Level(100, "lossless", "output = input"));
        for (Pass p : Compressor.PASSES) levels.add(new Level(p.threshold(), p.name(), p.description()));
        levels.add(new Level(30, "remove-dead-code", "every unused private member"));
        levels.add(new Level(1, "single-class", "one empty class that compiles"));
        levels.sort(Comparator.comparingInt(Level::quality).reversed());
        err.println("A level applies its own passes and every pass listed above it.");
        for (Level l : levels) err.printf(Locale.ROOT, "  %3d  %-18s %s%n", l.quality(), l.name(), l.description());
    }

    private static int usageError(PrintStream err, String message) {
        err.println("javapeg: " + message);
        err.println("Try javapeg --help");
        return 1;
    }

    private static long bytes(List<SourceFile> files) {
        return files.stream().mapToLong(f -> f.content().getBytes(StandardCharsets.UTF_8).length).sum();
    }

    private static List<SourceFile> readTree(Path root) {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(p -> p.toString().endsWith(".java") && Files.isRegularFile(p))
                    .sorted()
                    .map(p -> read(p, root.relativize(p).toString().replace('\\', '/')))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static SourceFile read(Path p, String relative) {
        try {
            return new SourceFile(relative, Files.readString(p, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void write(Path p, String content) {
        try {
            if (p.getParent() != null) Files.createDirectories(p.getParent());
            Files.writeString(p, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
