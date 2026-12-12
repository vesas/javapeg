package javapeg.edit;

import java.util.List;

/**
 * Group of edits that must be applied together.
 */
public record Change(String label, List<Edit> edits) {

    public Change {
        edits = List.copyOf(edits);
    }

    public static Change of(String label, Edit edit) {
        return new Change(label, List.of(edit));
    }
}
