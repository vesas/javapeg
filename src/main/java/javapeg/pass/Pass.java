package javapeg.pass;

import java.util.List;

import javapeg.edit.Change;

/** One kind of loss. A pass runs when the quality is at or below its threshold. */
public interface Pass {

    /** Short name for reports, such as {@code rename-locals}. */
    String name();

    /** What the pass throws away, in a few words. */
    String description();

    int threshold();

    /** The changes this pass would make to the current sources. Positions refer to those sources. */
    List<Change> plan(Workspace workspace, int quality);

    /** True if applying changes can expose more of them, so the pass should run again. */
    default boolean repeatUntilStable() {
        return false;
    }
}
