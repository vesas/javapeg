package javapeg.edit;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javapeg.SourceFile;

/** Applies edits to text. An edit that overlaps one already applied is skipped. */
public final class Edits {

    private Edits() {
    }

    public static String apply(String content, List<Edit> edits) {
        if (edits.isEmpty()) return content;
        List<Edit> sorted = new ArrayList<>(edits);
        // Outer edits first, so an edit nested inside a larger one is the one that gets skipped.
        sorted.sort(Comparator.comparingInt(Edit::start)
                .thenComparing(Comparator.comparingInt(Edit::end).reversed()));
        StringBuilder sb = new StringBuilder(content.length());
        int pos = 0;
        for (Edit e : sorted) {
            if (e.start() < pos) continue;
            sb.append(content, pos, e.start()).append(e.text());
            pos = e.end();
        }
        return sb.append(content, pos, content.length()).toString();
    }

    public static List<SourceFile> apply(List<SourceFile> files, Collection<Change> changes) {
        Map<String, List<Edit>> byPath = new HashMap<>();
        for (Change c : changes) {
            for (Edit e : c.edits()) {
                byPath.computeIfAbsent(e.path(), k -> new ArrayList<>()).add(e);
            }
        }
        List<SourceFile> out = new ArrayList<>(files.size());
        for (SourceFile f : files) {
            List<Edit> edits = byPath.get(f.path());
            out.add(edits == null ? f : f.withContent(apply(f.content(), edits)));
        }
        return out;
    }
}
