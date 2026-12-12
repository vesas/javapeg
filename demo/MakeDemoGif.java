import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;

import javapeg.Compressor;
import javapeg.SourceFile;
import javapeg.text.Lexer;
import javapeg.text.Token;

/**
 * Draws docs/demo.gif: one class compressed at falling quality levels. Every frame is real
 * compressor output, checked by javac. Run from the project root after "mvn package":
 *
 * <pre>java -cp target/classes demo/MakeDemoGif.java</pre>
 */
public class MakeDemoGif {

    record Level(int quality, String caption) {
    }

    static final List<Level> LEVELS = List.of(
            new Level(100, "lossless"),
            new Level(90, "short names for locals and parameters"),
            new Level(80, "short names for private fields and methods"),
            new Level(70, "no @Override"),
            new Level(50, "no comments, no logging"),
            new Level(30, "no dead code"),
            new Level(10, "method bodies become return null"),
            new Level(1, "one class that compiles and does nothing"));

    static final Path INPUT = Path.of("demo/input/shop/Cart.java");
    static final Path OUTPUT = Path.of("docs/demo.gif");

    // Colours from GitHub's dark theme.
    static final Color BG = new Color(0x0d1117);
    static final Color PANEL = new Color(0x161b22);
    static final Color BORDER = new Color(0x30363d);
    static final Color TEXT = new Color(0xe6edf3);
    static final Color DIM = new Color(0x8b949e);
    static final Color GUTTER = new Color(0x6e7681);
    static final Color KEYWORD = new Color(0xff7b72);
    static final Color STRING = new Color(0xa5d6ff);
    static final Color CONSTANT = new Color(0x79c0ff);
    static final Color COMMENT = new Color(0x8b949e);
    static final Color ANNOTATION = new Color(0xd2a8ff);
    static final Color TYPE = new Color(0xffa657);
    static final Color ACCENT = new Color(0x2f81f7);
    static final Color GREEN = new Color(0x3fb950);
    static final Color ADDED_BG = new Color(0x12261e);
    static final Color ADDED_BAR = new Color(0x2ea043);
    static final Color REMOVED_BG = new Color(0x2d1214);
    static final Color REMOVED_BAR = new Color(0xf85149);

    static final Set<String> KEYWORDS = Set.of(
            "abstract", "boolean", "break", "byte", "case", "catch", "char", "class", "continue", "default",
            "do", "double", "else", "enum", "extends", "final", "finally", "float", "for", "if", "implements",
            "import", "instanceof", "int", "interface", "long", "new", "package", "private", "protected",
            "public", "record", "return", "short", "static", "super", "switch", "synchronized", "this",
            "throw", "throws", "try", "var", "void", "volatile", "while");
    static final Set<String> CONSTANTS = Set.of("true", "false", "null");

    static final int WIDTH = 800;
    static final int HEADER = 76;
    static final int FOOTER = 36;
    static final int PAD = 12;
    static final int LINE = 17;
    static final int GUTTER_WIDTH = 44;

    record Snapshot(Level level, String code, List<String> lines, long bytes) {
    }

    enum Mark { NONE, ADDED, REMOVED }

    record Frame(BufferedImage image, int centis) {
    }

    private final Font font;
    private final Font bold;
    private final int height;
    private final long originalBytes;

    MakeDemoGif(int maxLines, long originalBytes) {
        this.font = monoFont();
        this.bold = font.deriveFont(Font.BOLD);
        this.height = HEADER + PAD + maxLines * LINE + PAD + FOOTER;
        this.originalBytes = originalBytes;
    }

    public static void main(String[] args) throws IOException {
        System.setProperty("java.awt.headless", "true");
        String original = Files.readString(INPUT).replace("\r\n", "\n");
        List<Snapshot> snapshots = new ArrayList<>();
        for (Level level : LEVELS) {
            Compressor.Result r = new Compressor(new Compressor.Options(level.quality(), List.of(), true))
                    .compress(List.of(new SourceFile("shop/Cart.java", original)));
            if (r.errorsAfter() != 0) throw new IllegalStateException("q" + level.quality() + " does not compile");
            String code = r.files().get(0).content();
            snapshots.add(new Snapshot(level, code, lines(code), code.getBytes().length));
        }
        int maxLines = snapshots.stream().mapToInt(s -> s.lines().size()).max().orElseThrow();
        MakeDemoGif gif = new MakeDemoGif(maxLines, snapshots.get(0).bytes());
        List<Frame> frames = gif.frames(snapshots);
        writeGif(frames, OUTPUT);
        System.out.printf(Locale.ROOT, "%s: %d frames, %,d bytes%n", OUTPUT, frames.size(), Files.size(OUTPUT));
    }

    List<Frame> frames(List<Snapshot> snapshots) {
        List<Frame> frames = new ArrayList<>();
        Snapshot first = snapshots.get(0);
        frames.add(new Frame(render(first, first.level().quality(), Map.of()), 250));
        for (int i = 1; i < snapshots.size(); i++) {
            Snapshot prev = snapshots.get(i - 1);
            Snapshot cur = snapshots.get(i);
            Map<Integer, Mark>[] marks = diff(prev.lines(), cur.lines());
            int from = prev.level().quality();
            int to = cur.level().quality();

            // 1. What is about to go, in red.
            frames.add(new Frame(render(prev, from, marks[0]), 90));
            // 2. The slider moves. Only the header changes, so only the header is stored.
            for (int step = 1; step <= 8; step++) {
                int q = from + (to - from) * step / 8;
                frames.add(new Frame(copy(render(prev, q, marks[0]).getSubimage(0, 0, WIDTH, HEADER)), 4));
            }
            // 3. A flash of 8x8 blocks, for JPEG's sake.
            frames.add(new Frame(blocks(render(prev, to, marks[0]), 8), 6));
            frames.add(new Frame(blocks(render(cur, to, marks[1]), 8), 6));
            // 4. The result, with what changed in green.
            boolean last = i == snapshots.size() - 1;
            frames.add(new Frame(render(cur, to, marks[1]), last ? 120 : 160));
            if (last) frames.add(new Frame(render(cur, to, Map.of()), 300));
        }
        return frames;
    }

    BufferedImage render(Snapshot snap, int shownQuality, Map<Integer, Mark> marks) {
        BufferedImage img = new BufferedImage(WIDTH, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(BG);
        g.fillRect(0, 0, WIDTH, height);
        drawHeader(g, snap, shownQuality);
        drawCode(g, snap, marks);
        drawFooter(g, snap);
        g.dispose();
        return img;
    }

    private void drawHeader(Graphics2D g, Snapshot snap, int q) {
        g.setColor(PANEL);
        g.fillRect(0, 0, WIDTH, HEADER);
        g.setColor(BORDER);
        g.fillRect(0, HEADER - 1, WIDTH, 1);

        g.setFont(font.deriveFont(15f));
        int x = 20;
        int y = 30;
        x = text(g, "$ ", DIM, x, y);
        x = text(g, "javapeg -q ", TEXT, x, y);
        g.setFont(bold.deriveFont(15f));
        x = text(g, String.valueOf(q), ACCENT, x, y);
        g.setFont(font.deriveFont(15f));
        text(g, " Cart.java", TEXT, x, y);

        String size = String.format(Locale.ROOT, "%,d bytes  %3.0f%%", snap.bytes(), 100.0 * snap.bytes() / originalBytes);
        int w = g.getFontMetrics().stringWidth(size);
        text(g, size, DIM, WIDTH - 20 - w, y);

        int left = 20;
        int right = WIDTH - 20;
        int trackY = 52;
        int knob = left + (int) Math.round((q - 1) / 99.0 * (right - left));
        g.setColor(BORDER);
        g.fillRoundRect(left, trackY - 2, right - left, 4, 4, 4);
        g.setColor(ACCENT);
        g.fillRoundRect(left, trackY - 2, knob - left, 4, 4, 4);
        g.setColor(TEXT);
        g.fillOval(knob - 7, trackY - 7, 14, 14);

        g.setFont(font.deriveFont(11f));
        text(g, "1", GUTTER, left, 72);
        String hundred = "100";
        text(g, hundred, GUTTER, right - g.getFontMetrics().stringWidth(hundred), 72);
    }

    private void drawCode(Graphics2D g, Snapshot snap, Map<Integer, Mark> marks) {
        int top = HEADER + PAD;
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        int ascent = (LINE + fm.getAscent() - fm.getDescent()) / 2;
        int charWidth = fm.charWidth('m');

        for (Map.Entry<Integer, Mark> e : marks.entrySet()) {
            int y = top + e.getKey() * LINE;
            g.setColor(e.getValue() == Mark.ADDED ? ADDED_BG : REMOVED_BG);
            g.fillRect(0, y, WIDTH, LINE);
            g.setColor(e.getValue() == Mark.ADDED ? ADDED_BAR : REMOVED_BAR);
            g.fillRect(0, y, 3, LINE);
        }
        for (int i = 0; i < snap.lines().size(); i++) {
            String n = String.valueOf(i + 1);
            text(g, n, GUTTER, GUTTER_WIDTH - 12 - fm.stringWidth(n), top + i * LINE + ascent);
        }

        List<Token> tokens = Lexer.lex(snap.code());
        int line = 0;
        int col = 0;
        for (int k = 0; k < tokens.size(); k++) {
            Token t = tokens.get(k);
            g.setColor(colour(tokens, k));
            String[] parts = t.text().replace("\r", "").split("\n", -1);
            for (int p = 0; p < parts.length; p++) {
                if (p > 0) {
                    line++;
                    col = 0;
                }
                String part = parts[p].replace("\t", "    ");
                if (!part.isBlank()) {
                    g.drawString(part, GUTTER_WIDTH + col * charWidth, top + line * LINE + ascent);
                }
                col += part.length();
            }
        }
    }

    private void drawFooter(Graphics2D g, Snapshot snap) {
        int top = height - FOOTER;
        g.setColor(PANEL);
        g.fillRect(0, top, WIDTH, FOOTER);
        g.setColor(BORDER);
        g.fillRect(0, top, WIDTH, 1);

        int mid = top + FOOTER / 2;
        Path2D check = new Path2D.Double();
        check.moveTo(20, mid);
        check.lineTo(24, mid + 4);
        check.lineTo(32, mid - 5);
        g.setColor(GREEN);
        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(check);

        g.setFont(font.deriveFont(13f));
        FontMetrics fm = g.getFontMetrics();
        int baseline = mid + (fm.getAscent() - fm.getDescent()) / 2;
        text(g, "compiles", GREEN, 40, baseline);
        String caption = snap.level().caption();
        text(g, caption, TEXT, WIDTH - 20 - fm.stringWidth(caption), baseline);
    }

    private static int text(Graphics2D g, String s, Color c, int x, int y) {
        g.setColor(c);
        g.drawString(s, x, y);
        return x + g.getFontMetrics().stringWidth(s);
    }

    private static Color colour(List<Token> tokens, int k) {
        Token t = tokens.get(k);
        switch (t.kind()) {
            case LINE_COMMENT, BLOCK_COMMENT:
                return COMMENT;
            case LITERAL:
                char c = t.text().charAt(0);
                return Character.isDigit(c) || c == '.' ? CONSTANT : STRING;
            case IDENTIFIER:
                if (CONSTANTS.contains(t.text())) return CONSTANT;
                if (KEYWORDS.contains(t.text())) return KEYWORD;
                if (k > 0 && tokens.get(k - 1).isSymbol('@')) return ANNOTATION;
                return Character.isUpperCase(t.text().charAt(0)) ? TYPE : TEXT;
            case SYMBOL:
                return t.isSymbol('@') ? ANNOTATION : TEXT;
            default:
                return TEXT;
        }
    }

    /** Lines of before that go (index into before) and lines of after that are new (index into after). */
    @SuppressWarnings("unchecked")
    static Map<Integer, Mark>[] diff(List<String> before, List<String> after) {
        int n = before.size();
        int m = after.size();
        int[][] lcs = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                lcs[i][j] = before.get(i).equals(after.get(j)) ? lcs[i + 1][j + 1] + 1
                        : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
            }
        }
        Map<Integer, Mark> removed = new HashMap<>();
        Map<Integer, Mark> added = new HashMap<>();
        int i = 0;
        int j = 0;
        while (i < n || j < m) {
            if (i < n && j < m && before.get(i).equals(after.get(j))) {
                i++;
                j++;
            } else if (j >= m || (i < n && lcs[i + 1][j] >= lcs[i][j + 1])) {
                if (!before.get(i).isBlank()) removed.put(i, Mark.REMOVED);
                i++;
            } else {
                if (!after.get(j).isBlank()) added.put(j, Mark.ADDED);
                j++;
            }
        }
        return new Map[] {removed, added};
    }

    /** The code area in blocks of size x size pixels, each the average of its pixels. */
    static BufferedImage blocks(BufferedImage src, int size) {
        BufferedImage out = copy(src);
        for (int by = HEADER; by < src.getHeight() - FOOTER; by += size) {
            for (int bx = 0; bx < src.getWidth(); bx += size) {
                int w = Math.min(size, src.getWidth() - bx);
                int h = Math.min(size, src.getHeight() - FOOTER - by);
                long r = 0, gr = 0, b = 0;
                for (int y = by; y < by + h; y++) {
                    for (int x = bx; x < bx + w; x++) {
                        int rgb = src.getRGB(x, y);
                        r += (rgb >> 16) & 0xff;
                        gr += (rgb >> 8) & 0xff;
                        b += rgb & 0xff;
                    }
                }
                int count = w * h;
                int avg = (int) (r / count) << 16 | (int) (gr / count) << 8 | (int) (b / count);
                for (int y = by; y < by + h; y++) {
                    for (int x = bx; x < bx + w; x++) out.setRGB(x, y, avg);
                }
            }
        }
        return out;
    }

    static BufferedImage copy(BufferedImage src) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return out;
    }

    static List<String> lines(String code) {
        String trimmed = code.endsWith("\n") ? code.substring(0, code.length() - 1) : code;
        return List.of(trimmed.split("\n", -1));
    }

    static Font monoFont() {
        Set<String> installed = Set.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
        for (String name : List.of("JetBrains Mono", "Cascadia Mono", "SF Mono", "Menlo", "DejaVu Sans Mono", "Consolas")) {
            if (installed.contains(name)) return new Font(name, Font.PLAIN, 13);
        }
        return new Font(Font.MONOSPACED, Font.PLAIN, 13);
    }

    static void writeGif(List<Frame> frames, Path out) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.deleteIfExists(out);
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(out.toFile())) {
            writer.setOutput(ios);
            writer.prepareWriteSequence(null);
            boolean first = true;
            for (Frame f : frames) {
                ImageWriteParam param = writer.getDefaultWriteParam();
                IIOMetadata meta = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(f.image()), param);
                String format = meta.getNativeMetadataFormatName();
                IIOMetadataNode root = (IIOMetadataNode) meta.getAsTree(format);
                IIOMetadataNode control = child(root, "GraphicControlExtension");
                control.setAttribute("disposalMethod", "doNotDispose");
                control.setAttribute("userInputFlag", "FALSE");
                control.setAttribute("transparentColorFlag", "FALSE");
                control.setAttribute("delayTime", Integer.toString(f.centis()));
                control.setAttribute("transparentColorIndex", "0");
                if (first) {
                    IIOMetadataNode loop = new IIOMetadataNode("ApplicationExtension");
                    loop.setAttribute("applicationID", "NETSCAPE");
                    loop.setAttribute("authenticationCode", "2.0");
                    loop.setUserObject(new byte[] {1, 0, 0});
                    child(root, "ApplicationExtensions").appendChild(loop);
                    first = false;
                }
                meta.setFromTree(format, root);
                writer.writeToSequence(new IIOImage(f.image(), null, meta), param);
            }
            writer.endWriteSequence();
        }
        writer.dispose();
    }

    private static IIOMetadataNode child(IIOMetadataNode root, String name) {
        for (int i = 0; i < root.getLength(); i++) {
            if (root.item(i).getNodeName().equals(name)) return (IIOMetadataNode) root.item(i);
        }
        IIOMetadataNode node = new IIOMetadataNode(name);
        root.appendChild(node);
        return node;
    }
}
