package fpmbuild.build;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;

/** Tutorial spec steps that must run separately from the Maven package lifecycle. */
public final class TutorialPackaging {
    private TutorialPackaging() {}

    public static void run(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Expected resolve PROJECT or installable FILE.fpm");
        Path input = Path.of(args[1]).toAbsolutePath().normalize();
        switch (args[0]) {
            case "resolve" -> {
                // Generate the client classifier before Maven evaluates compile-game dependencies.
                var command = ProjectBuilder.executablePrefix("mvn");
                command.addAll(List.of("-DresolveOnly", "generate-sources"));
                new CommandRunner().run(command, input, Map.of(), false);
            }
            case "installable" -> {
                if (!input.toString().endsWith(".fpm") || !Files.isRegularFile(input)) {
                    throw new IOException("Expected an existing .fpm package: " + input);
                }
                Files.copy(input, Path.of(input + ".jar"), StandardCopyOption.REPLACE_EXISTING);
            }
            default -> throw new IllegalArgumentException("Unknown tutorial packaging step: " + args[0]);
        }
    }
}
