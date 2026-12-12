package javapeg.pass;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javapeg.SourceFile;
import javapeg.javac.FileContext;
import javapeg.javac.Javac;
import javapeg.text.TokenIndex;

/** The current state of the sources, as one pass sees it. Parsing happens on first use. */
public final class Workspace {

    private final List<SourceFile> files;
    private final List<String> javacOptions;
    private final Map<String, TokenIndex> tokens = new HashMap<>();
    private List<FileContext> parsed;
    private List<FileContext> attributed;

    public Workspace(List<SourceFile> files, List<String> javacOptions) {
        this.files = files;
        this.javacOptions = javacOptions;
    }

    public List<SourceFile> files() {
        return files;
    }

    /** Syntax trees only. Enough for passes that work on the shape of the code. */
    public List<FileContext> parsed() {
        if (attributed != null) return attributed;
        if (parsed == null) parsed = Javac.run(files, javacOptions, false).files();
        return parsed;
    }

    /** Syntax trees with every name resolved to the declaration it refers to. */
    public List<FileContext> attributed() {
        if (attributed == null) attributed = Javac.run(files, javacOptions, true).files();
        return attributed;
    }

    public TokenIndex tokens(SourceFile file) {
        return tokens.computeIfAbsent(file.path(), p -> new TokenIndex(file.content()));
    }
}
