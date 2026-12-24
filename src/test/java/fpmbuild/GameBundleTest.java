package fpmbuild;

import fpmbuild.build.BuildContext;
import fpmbuild.build.SpecBuildEngine;
import fpmbuild.packagefmt.GameBundle;
import fpmbuild.spec.SpecParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import static org.junit.jupiter.api.Assertions.*;

class GameBundleTest {
    @TempDir Path root;

    private Path jar(String name, String entry) throws Exception {
        Path path = root.resolve(name);
        Files.createDirectories(path.getParent());
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().putValue("Manifest-Version", "1.0");
        manifest.getMainAttributes().putValue("Host", name);
        try (var out = new JarOutputStream(Files.newOutputStream(path), manifest)) {
            out.putNextEntry(new JarEntry(entry));
            out.write(name.getBytes());
        }
        return path;
    }

    @Test void packagesCombinedAndHostVariants() throws Exception {
        jar("bridge.jar", "META-INF/services/test.Provider");
        Path game = jar("SOURCES/demo/target/z-1.jar", "Game.class");
        Path helper = jar("a.jar", "Helper.class");
        byte[] original = Files.readAllBytes(game);
        var spec = Files.writeString(root.resolve("demo.spec"), """
                Name: demo
                Version: 1
                Release: 2
                %build
                cd SOURCES/demo
                buildfpm --variant forge --outer ../../bridge.jar --nested target/z-*.jar --nested "%s"
                buildfpm . --variant neoforge --outer ../../bridge.jar --nested target/z-1.jar
                buildfpm --outer ../../bridge.jar --nested target/z-1.jar
                %install
                """.replace("%s", helper.toString()));
        var result = new SpecBuildEngine().build(new SpecParser().parse(spec), new BuildContext(root, "fc12"), true);
        assertEquals(3, result.packages().size());
        assertArrayEquals(original, Files.readAllBytes(game));
        for (String suffix : List.of("-forge", "-neoforge", "")) {
            String base = "demo-1-2" + suffix + ".noarch";
            Path output = root.resolve("FPMS/" + base + ".fpm.jar");
            assertEquals(-1, Files.mismatch(output, root.resolve("FPMS/" + base + ".fpm")));
            assertTrue(Files.exists(root.resolve("SFPMS/" + base + ".sfpm")));
            assertTrue(Files.exists(root.resolve("BUILD/" + base + ".zip")));
            try (var jar = new JarFile(output.toFile())) {
                assertEquals("bridge.jar", jar.getManifest().getMainAttributes().getValue("Host"));
                assertEquals("bridge.jar", new String(jar.getInputStream(jar.getEntry("META-INF/services/test.Provider")).readAllBytes()));
                assertNull(jar.getEntry("Game.class"));
                String prefix = "META-INF/featurecreep/";
                assertArrayEquals(original, jar.getInputStream(jar.getEntry(prefix + "z-1.jar")).readAllBytes());
                assertEquals(suffix.equals("-forge") ? "z-1.jar\na.jar\n" : "z-1.jar\n",
                        new String(jar.getInputStream(jar.getEntry(prefix + "game.list")).readAllBytes()));
            }
        }
    }

    @Test void rejectsInvalidInputs() throws Exception {
        jar("outer.jar", "service");
        jar("a.jar", "a");
        jar("bad name.jar", "bad");
        jar("other/A.jar", "duplicate");
        assertThrows(IllegalArgumentException.class, () -> GameBundle.parse(root,
                List.of("--variant", "../bad", "--outer", "outer.jar", "--nested", "a.jar")));
        for (String name : List.of("*.jar", "missing.jar", "bad name.jar", "other/A.jar")) {
            assertThrows(IllegalArgumentException.class, () -> GameBundle.parse(root,
                    List.of("--variant", "forge", "--outer", "outer.jar", "--nested", "a.jar", "--nested", name)));
        }
    }
}
