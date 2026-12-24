package fpmbuild.packagefmt;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.jar.JarFile;

/** Explicit inputs for a service JAR carrying ordered, opaque GAME JARs. */
public record GameBundle(String variant, Path outer, List<Path> nested) {
    public GameBundle {
        nested = List.copyOf(nested);
        if ((variant != null && !variant.matches("[A-Za-z0-9][A-Za-z0-9_-]*")) || outer == null || nested.isEmpty())
            throw new IllegalArgumentException("Expected [--variant NAME] --outer JAR --nested JAR [--nested JAR ...]");
        var names = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for (Path jar : nested) {
            String name = jar.getFileName().toString();
            if (!name.matches("[A-Za-z0-9][A-Za-z0-9._+-]*[.]jar") || !names.add(name))
                throw new IllegalArgumentException("Invalid or duplicate GAME JAR basename: " + name);
        }
    }

    public static GameBundle parse(Path cwd, List<String> args) throws IOException {
        String variant = null;
        Path outer = null;
        List<Path> nested = new ArrayList<>();
        for (int i = 0; i < args.size(); i += 2) {
            String key = args.get(i);
            if (i + 1 >= args.size() || args.get(i + 1).startsWith("--"))
                throw new IllegalArgumentException("Missing value for " + key);
            String value = args.get(i + 1);
            switch (key) {
                case "--variant" -> {
                    if (variant != null) throw new IllegalArgumentException("Duplicate --variant");
                    variant = value;
                }
                case "--outer" -> {
                    if (outer != null) throw new IllegalArgumentException("Duplicate --outer");
                    outer = resolve(cwd, value);
                }
                case "--nested" -> nested.add(resolve(cwd, value));
                default -> throw new IllegalArgumentException("Unsupported bundle option: " + key);
            }
        }
        return new GameBundle(variant, outer, nested);
    }

    private static Path resolve(Path cwd, String value) throws IOException {
        // Split before Path.of so wildcard characters work on Windows too.
        int split = Math.max(value.lastIndexOf('/'), value.lastIndexOf(java.io.File.separatorChar)) + 1;
        Path dir = cwd.resolve(value.substring(0, split)).normalize();
        String pattern = value.substring(split);
        try (var files = Files.newDirectoryStream(dir, pattern)) {
            Path match = null;
            for (Path file : files) {
                if (!Files.isRegularFile(file)) continue;
                if (match != null) throw new IllegalArgumentException("Ambiguous JAR: " + value);
                match = file;
            }
            if (match == null) throw new IllegalArgumentException("No matching JAR: " + value);
            try (var jar = new JarFile(match.toFile())) { return match; }
        }
    }

    void stage(Path packing) throws IOException {
        Path dir = Files.createDirectories(packing.resolve("META-INF/featurecreep"));
        List<String> names = new ArrayList<>();
        for (Path jar : nested) {
            String name = jar.getFileName().toString();
            Files.copy(jar, dir.resolve(name));
            names.add(name);
        }
        Files.writeString(dir.resolve("game.list"), String.join("\n", names) + "\n", StandardOpenOption.CREATE_NEW);
    }
}
