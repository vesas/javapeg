package javapeg;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import javapeg.javac.Javac;
import javapeg.text.Lexer;

class CompressorTest {

    private static final Path SAMPLES = Path.of("src/test/resources/samples");
    private static final List<String> SAMPLE_NAMES = List.of("inventory", "edges", "project");
    private static final int[] QUALITIES = {100, 95, 90, 85, 80, 75, 70, 60, 50, 40, 30, 20, 10, 5, 2, 1};

    static Stream<Arguments> everySampleAtEveryLevel() {
        List<Arguments> cases = new ArrayList<>();
        for (String sample : SAMPLE_NAMES) {
            for (int q : QUALITIES) cases.add(Arguments.of(sample, q));
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "{0} at quality {1}")
    @MethodSource("everySampleAtEveryLevel")
    void outputCompilesAtEveryLevel(String sample, int quality) {
        List<SourceFile> input = load(sample);
        assertEquals(0, Javac.errorCount(input, List.of()), "the sample itself must compile");

        Compressor.Result result = compress(input, quality);

        assertEquals(0, result.errorsAfter(), () -> "output does not compile:\n" + joined(result.files()));
        List<String> dropped = result.steps().stream().flatMap(s -> s.rejectedLabels().stream()).toList();
        assertEquals(List.of(), dropped, "a pass proposed changes that broke the build");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("sampleNames")
    void sizeNeverGrowsAsQualityDrops(String sample) {
        List<SourceFile> input = load(sample);
        long previous = size(input);
        for (int q : QUALITIES) {
            long size = size(compress(input, q).files());
            assertTrue(size <= previous, sample + " grew at quality " + q + ": " + size + " > " + previous);
            previous = size;
        }
    }

    static Stream<String> sampleNames() {
        return SAMPLE_NAMES.stream();
    }

    @Test
    void quality100IsLossless() {
        List<SourceFile> input = load("inventory");
        assertEquals(input, compress(input, 100).files());
    }

    @Test
    void quality90ShortensLocalsButKeepsTheRest() {
        String out = single(compress(load("inventory"), 90));
        for (String local : List.of("previousStock", "updatedStock", "reservedUnits", "availableUnits", "purgedCount")) {
            assertFalse(out.contains(local), local + " should be renamed");
        }
        assertTrue(out.contains("private final Map<String, Integer> stockBySku"), "fields keep their names at 90");
        assertTrue(out.contains("public synchronized int available(String a)"), out);
        assertTrue(out.contains("Keeps track of stock levels"), "comments stay at 90");
    }

    @Test
    void quality80ShortensPrivateFieldsAndMethods() {
        String out = single(compress(load("inventory"), 80));
        assertFalse(out.contains("stockBySku"));
        assertFalse(out.contains("reservationsFor"));
        assertTrue(out.contains("RESERVATION_TTL"), "public names never change");
    }

    @Test
    void quality50DropsCommentsAndLogging() {
        String out = single(compress(load("inventory"), 50));
        assertTrue(Lexer.lex(out).stream().noneMatch(t -> t.isComment()), out);
        for (String gone : List.of("LOGGER", "System.out", "System.err", "java.util.logging", "Copyright")) {
            assertFalse(out.contains(gone), gone + " should be gone:\n" + out);
        }
        assertTrue(out.contains("public synchronized boolean commit("), out);
    }

    @Test
    void quality50ReplacesLoggingThatIsTheOnlyStatementOfABranch() {
        String out = joined(compress(load("edges"), 50).files());
        assertTrue(out.contains("case 0 -> {}"), out);
        assertTrue(out.contains("() -> {}"), out);
        assertFalse(out.contains("printStackTrace"));
    }

    @Test
    void quality10KeepsSignaturesAndEmptiesBodies() {
        String out = single(compress(load("inventory"), 10));
        assertTrue(out.contains("return null;"), out);
        assertTrue(out.contains("return 0;"), out);
        assertTrue(out.contains("return false;"), out);
        for (String method : List.of("receive(", "available(", "reserve(", "commit(", "purgeExpired(",
                "lowStock(", "fillRatio(", "main(")) {
            assertTrue(out.contains(method), method + " should survive:\n" + out);
        }
        assertFalse(out.contains("for ("), "no loops left");
    }

    @Test
    void quality10KeepsWhatRecordsAndConstructorsNeed() {
        String out = joined(compress(load("edges"), 10).files());
        assertTrue(out.contains("this(a, a);") || out.contains("this(both, both);"), out);
        assertTrue(out.contains("this.lo = lo;"), out);
        assertFalse(out.contains("static {"), out);
    }

    @Test
    void quality1IsOneEmptyClass() {
        Compressor.Result result = compress(load("inventory"), 1);
        assertEquals(1, result.files().size());
        assertEquals("package shop;\n\npublic class InventoryService {\n}\n", result.files().get(0).content());
    }

    @Test
    void quality1OnAProjectKeepsOnlyTheMainClass() {
        Compressor.Result result = compress(load("project"), 1);
        assertEquals(1, result.files().size());
        assertEquals("app/Main.java", result.files().get(0).path());
        assertEquals("package app;\n\npublic class Main {\n}\n", result.files().get(0).content());
    }

    @Test
    void aChangeThatBreaksTheBuildIsDroppedAndTheRestKept() {
        // The second println assigns x. Removing it would leave x unassigned at "return x".
        String source = """
                class A {
                    int f() {
                        int x;
                        System.out.println("start");
                        System.out.println(x = 5);
                        System.out.println("end");
                        return x;
                    }
                }
                """;
        Compressor.Result result = compress(List.of(new SourceFile("A.java", source)), 50);
        assertEquals(0, result.errorsAfter());
        Compressor.Step logging = result.steps().stream()
                .filter(s -> s.pass().equals("strip-logging")).findFirst().orElseThrow();
        assertEquals(2, logging.applied());
        assertEquals(1, logging.rejected());
        String out = result.files().get(0).content();
        assertFalse(out.contains("\"start\""), out);
        assertFalse(out.contains("\"end\""), out);
        assertTrue(out.contains("System.out.println(a = 5);"), out);
    }

    @Test
    void tinyMethodGetsTinyBody() {
        List<SourceFile> input = List.of(new SourceFile("A.java", "class A { int f() { int x = 1; return x; } }"));
        assertEquals("class A { int f() { return 0; } }", compress(input, 10).files().get(0).content());
    }

    private static Compressor.Result compress(List<SourceFile> input, int quality) {
        return new Compressor(new Compressor.Options(quality, List.of(), true)).compress(input);
    }

    private static String single(Compressor.Result result) {
        assertEquals(1, result.files().size());
        return result.files().get(0).content();
    }

    private static String joined(List<SourceFile> files) {
        StringBuilder sb = new StringBuilder();
        for (SourceFile f : files) sb.append("// ").append(f.path()).append('\n').append(f.content()).append('\n');
        return sb.toString();
    }

    private static long size(List<SourceFile> files) {
        return files.stream().mapToLong(f -> f.content().getBytes(StandardCharsets.UTF_8).length).sum();
    }

    static List<SourceFile> load(String sample) {
        Path root = SAMPLES.resolve(sample);
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(p -> p.toString().endsWith(".java")).sorted().map(p -> {
                try {
                    String rel = root.relativize(p).toString().replace('\\', '/');
                    return new SourceFile(rel, Files.readString(p).replace("\r\n", "\n"));
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            }).toList();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
