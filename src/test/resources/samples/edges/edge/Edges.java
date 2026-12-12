package edge;

import java.io.IOException;
import java.io.Serial;
import java.io.Serializable;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;

import static java.lang.Math.max;

/** Language corners that each pass has to get right. */
public class Edges implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private static final Logger LOG = Logger.getLogger(Edges.class.getName());

    private static final Map<String, Integer> CACHE;

    static {
        CACHE = new HashMap<>(); // blank static final, set in a static block
        CACHE.put("one", 1);
    }

    private final int width, height;
    private final String label;
    private int counter = 0;

    {
        counter++;
    }

    public Edges(int width, int height) {
        this(width, height, "w" + width);
    }

    public Edges(int width, int height, String label) {
        super();
        this.width = width;
        this.height = height;
        this.label = label;
        LOG.fine("created " + label);
    }

    public record Point(int x, int y) {
        public Point {
            if (x < 0) throw new IllegalArgumentException("x");
        }

        public Point(int both) {
            this(both, both);
        }

        public int sum() {
            int total = x + y;
            return total;
        }
    }

    record Range(int lo, int hi) {
        Range(int lo, int hi) {
            this.lo = Math.min(lo, hi);
            this.hi = Math.max(lo, hi);
        }
    }

    enum Op {
        ADD("+") {
            int apply(int left, int right) {
                return left + right;
            }
        },
        MUL("*") {
            int apply(int left, int right) {
                return left * right;
            }
        };

        private final String symbol;

        Op(String symbol) {
            this.symbol = symbol;
        }

        abstract int apply(int left, int right);

        String symbol() {
            return symbol;
        }
    }

    sealed interface Shape permits Circle, Square {}

    record Circle(double radius) implements Shape {}

    record Square(double side) implements Shape {}

    static double area(Shape shape) {
        return switch (shape) {
            case Circle c -> Math.PI * c.radius() * c.radius();
            case Square(double side) -> side * side;
        };
    }

    interface Greeter {
        String greet(String name);

        default String greetAll(List<String> names) {
            StringBuilder out = new StringBuilder();
            for (String name : names) out.append(greet(name)).append('\n');
            return out.toString();
        }

        private static String clean(String s) {
            return s.trim();
        }

        static String cleaned(String s) {
            return clean(s);
        }
    }

    @FunctionalInterface
    interface Counter {
        long next();
    }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <T> List<T> listOf(T... items) {
        List<T> result = new ArrayList<>();
        for (T item : items) result.add(item);
        return result;
    }

    public char firstChar(String text) { return text.isEmpty() ? '?' : text.charAt(0); }

    public boolean isWide() {
        return width > height;
    }

    public long area() {
        long w = width;
        return w * height;
    }

    public byte tiny() { return 1; }

    public short small() { return 2; }

    public float half() { return 0.5f; }

    public int[] dims() {
        return new int[] {width, height};
    }

    public String describe(Object o) {
        if (o instanceof String str && !str.isBlank()) return "string " + str;
        String text = """
            /* not a comment */ // not one either
            "quoted" and \"""escaped\"""
            """;
        var var = text.length();
        int a1 = 0, b1 = a1 + 1;
        outer:
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                if (i * j > 2) break outer;
                if (j == 1) System.out.println("j=" + j);
            }
        }
        switch (var % 3) {
            case 0 -> LOG.info("zero");
            case 1 -> {
                LOG.info("one");
            }
            default -> counter++;
        }
        switch (var % 2) {
            case 0:
                LOG.info("even");
                break;
            default:
                break;
        }
        Runnable r = () -> LOG.info("run");
        Runnable anon = new Runnable() {
            int calls;

            @Override
            public void run() {
                calls++;
                System.out.println(label + calls);
            }
        };
        class Local {
            int twice(int value) {
                return value * 2;
            }
        }
        int twice = new Local().twice(b1);
        try (var reader = new StringReader(text)) {
            int ch = reader.read();
            counter += ch;
        } catch (IOException | RuntimeException e) {
            e.printStackTrace();
        }
        if (var > 100) LOG.warning("long text");
        BiFunction<Integer, Integer, Integer> add = (x, y) -> x + y;
        Function<Integer, Integer> inc = (var n) -> n + 1;
        Supplier<Integer> sup = () -> max(add.apply(1, 2), inc.apply(twice));
        r.run();
        anon.run();
        return "obj" + sup.get() + area(new Circle(1)) + /* inline */ Op.ADD.apply(1, 2);
    }

    private static int unusedHelper(int value) {
        return value * 3;
    }

    private int usedHelper(int value) {
        return value + counter;
    }

    public int callHelper() {
        return usedHelper(1);
    }

    static class Node<T extends Comparable<T>> {
        private T value;
        private Node<T> next;

        Node(T value) {
            this.value = value;
        }

        boolean less(Node<T> other) {
            return value.compareTo(other.value) < 0;
        }

        Node<T> link(Node<T> n) {
            this.next = n;
            return next;
        }
    }

    private static class Unused {
    }

    public static void main(String[] args) {
        Edges e = new Edges(3, 4);
        System.out.println(e.describe("x"));
    }
}
