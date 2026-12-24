package fpmbuild.build;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UniversalBridgeTest {
    @Test void profileResolutionKeepsPathsWithSpacesAndSeparateOutputDirectories() {
        Path root = Path.of("bridge project");
        for (String profile : new String[]{"forge", "neo", "boot", "plexus", "modern"}) {
            Path output = root.resolve("libs-" + profile);
            var args = UniversalBridge.resolutionArgs(root.resolve("pom.xml"), profile, output);
            assertEquals(root.resolve("pom.xml").toString(), args.get(args.indexOf("-f") + 1));
            assertTrue(args.contains("-P" + profile));
            assertTrue(args.contains("-DoutputDirectory=" + output));
            assertTrue(args.contains("-Dmdep.stripVersion=true"));
        }
    }
}
