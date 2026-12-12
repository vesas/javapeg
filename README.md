# javapeg

Lossy compression for Java source code. JPEG for Java.

Output compiles at every quality level.

![One class compressed from quality 100 down to 1. Each step marks the lines that go in red and the new lines in green.](docs/demo.gif)

| Quality | What is lost |
|--------:|--------------|
| 100 | Nothing. Output = input. |
| 90 | Local variables and parameters get short names (`a`, `b`, `c`...). |
| 80 | Private fields and private methods get short names. |
| 70 | Metadata annotations (`@Override`, `@SuppressWarnings`, `@Deprecated`...). Extra blank lines. |
| 50 | Comments, Javadoc, logging, `System.out`/`System.err` prints, `printStackTrace()`. Unused imports. Logger fields. |
| 30 | Every unused private field, method and nested class. |
| 10 | Method bodies become `return null;` (`0` or `false` for primitives). Constructors keep only `this(...)`/`super(...)`. |
| 1 | One empty class that compiles and does nothing. |

Each level also applies everything above it. A value between two levels acts like the level above it: 60 acts like 70, 20 like 30.

## Build and run

Needs JDK 21 or newer, and Maven.

```
mvn package
java -jar target/javapeg-0.1.0.jar -q 50 src/main/java/com/acme/Foo.java
java -jar target/javapeg-0.1.0.jar -q 10 -o compressed/ src/main/java
```

A single file goes to stdout unless you give `-o`. A directory needs `-o`. The report goes to stderr:

```
javapeg q=10: 1 file, 5,707 -> 1,173 bytes (20.6%)
  strip-logging          8 changes
  strip-comments         1 change
  ...
  output compiles
```

Options:

- `-q, --quality N`: 1 to 100. The default is 75, the same as libjpeg.
- `-o, --output PATH`: the output file or directory.
- `-cp, --classpath CP`: the classpath for the compile check, if your code uses libraries.
- `--release N`: the Java release for the compile check.
- `--no-verify`: skip the compile checks. This is faster, but nothing guarantees the output compiles.
- `--levels`: print the table above.

See `examples/` for one class at quality 90, 50, 10 and 1.

## How the "always compiles" guarantee works

javapeg uses the JDK's own compiler (`javax.tools` and `com.sun.source`). It needs no other libraries.

1. Each pass reads javac's syntax tree and proposes small changes. One change is, for example, one variable renamed everywhere it is used, or one method body emptied.
2. After each pass, javapeg compiles the result in memory.
3. If it does not compile, javapeg splits the changes in half and tries each half. It keeps splitting until it finds the changes that break the build. It drops those and keeps the rest.

Renaming uses javac's symbol resolution, so a rename touches only the uses of that symbol.

If the input does not compile (for example, a library is missing from `--classpath`), the check only ensures that the error count does not go up.

## Limits

- Only compilation is guaranteed. Behavior changes from quality 50 down.
- Logging is found by name: calls on a variable named like `log` or `logger`, on `getLogger(...)`, or on `System.out`/`System.err`. A logger with another name is kept.
- Names that code may look up at run time are left alone: non-private names, record components, serialization members (`serialVersionUID`, `readObject`...) and annotated private members.
- A directory is compressed as one project. At quality 1 it becomes one file: the class with `main`, or the first class if there is none.

## Tests

```
mvn test
```

The tests compress three samples (`src/test/resources/samples`) at 16 quality levels. They check that every output compiles, that no change had to be dropped, and that the size never grows as quality drops.

## The demo GIF

`docs/demo.gif` is drawn in Java from real compressor output. The script stops if any level fails to compile. To make it again after a change:

```
mvn package
java -cp target/classes demo/MakeDemoGif.java
```

The script compresses `demo/input/shop/Cart.java` at each level and draws the frames with Java2D. javapeg's own lexer colors the code, and `javax.imageio` writes the GIF.
