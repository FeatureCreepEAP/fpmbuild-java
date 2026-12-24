package fpmbuild.build;

import fpmbuild.packagefmt.ZipTools;
import fpmbuild.util.FileTrees;
import fpmbuild.util.Hashing;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.stream.Collectors;
import javax.tools.ToolProvider;

/** Builds the Minecraft service envelope. GameBundle adds the GAME classifier separately. */
final class UniversalBridge {
    private final Path root, module;
    private final boolean quiet;
    private static final String MIXIN_SHA = "1f0ae44db7295f8626f33b1dc0ad7f043d8954a8d6847247875fcc5dfcecc934";

    UniversalBridge(Path root, Path module, boolean quiet) {
        this.root = root.toAbsolutePath();
        this.module = module.toAbsolutePath();
        this.quiet = quiet;
    }

    private void maven(String... args) throws Exception {
        var command = ProjectBuilder.executablePrefix("mvn");
        command.add("-B");
        String repo = System.getenv("MAVEN_REPO");
        if (repo != null && !repo.isBlank()) command.add("-Dmaven.repo.local=" + Path.of(repo).toAbsolutePath());
        command.addAll(List.of(args));
        new CommandRunner().run(command, module, Map.of(), quiet);
    }

    private static List<Path> files(Path dir, String suffix) throws IOException {
        try (var stream = Files.walk(dir)) {
            return stream.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(suffix)).sorted().toList();
        }
    }

    private Path artifact(String suffix) throws IOException {
        try (var stream = Files.list(module.resolve("target"))) {
            var matches = stream.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(suffix)).toList();
            if (matches.size() != 1) throw new IOException("Expected one *" + suffix + " in " + module + "/target: " + matches);
            return matches.getFirst();
        }
    }

    private void compile(Path output, int release, List<Path> classpath, String... inputs) throws IOException {
        Files.createDirectories(output);
        var args = new ArrayList<>(List.of("--release", Integer.toString(release), "-proc:none", "-encoding", "UTF-8",
                "-d", output.toString(), "-cp", classpath.stream().distinct().map(Path::toString).collect(Collectors.joining(File.pathSeparator))));
        for (String input : inputs) {
            for (Path source : files(root.resolve(input), ".java")) args.add(source.toString());
        }
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null || compiler.run(null, null, null, args.toArray(String[]::new)) != 0)
            throw new IOException("Bridge compilation requires JDK 25 and host libraries: " + String.join(", ", inputs));
    }

    private static void service(Path stage, String spi, String impl) throws IOException {
        Path services = Files.createDirectories(stage.resolve("META-INF/services"));
        Files.writeString(services.resolve(spi), "asbestosstar.fc.bridge." + impl + "\n");
    }

    static List<String> resolutionArgs(Path pom, String profile, Path output) {
        return List.of("-f", pom.toString(), "-P" + profile,
                "org.apache.maven.plugins:maven-dependency-plugin:3.8.1:copy-dependencies",
                "-Dmdep.stripVersion=true", "-DoutputDirectory=" + output);
    }

    private Path resolve(Path stage, String profile) throws Exception {
        Path output = Files.createDirectory(stage.resolveSibling("libs-" + profile));
        maven(resolutionArgs(root.resolve("pom.xml"), profile, output).toArray(String[]::new));
        return output;
    }

    private Path hosts(Path stage) throws Exception {
        Path forge = resolve(stage, "forge");
        Path neo = resolve(stage, "neo");
        compile(stage, 21, List.of(forge.resolve("modlauncher.jar"), forge.resolve("securemodules.jar"),
                forge.resolve("asm.jar"), forge.resolve("asm-tree.jar")), "common/src", "forge/src");
        var forgeCp = new ArrayList<>(files(forge, ".jar"));
        forgeCp.add(stage);
        compile(stage, 25, forgeCp, "bundle/ForgeLocator.java");
        var cp = files(neo, ".jar");
        compile(stage, 25, cp, "common/src", "neo/src", "bundle/NeoLocator.java");
        for (String host : List.of("forge", "neo")) FileTrees.copySourceTree(root.resolve(host + "/resources"), stage);
        service(stage, "net.minecraftforge.forgespi.locating.IModLocator", "ForgeLocator");
        service(stage, "net.neoforged.neoforgespi.locating.IModFileCandidateLocator", "NeoLocator");
        return forge;
    }

    private void boot(Path stage, Path boot, Path vanilla) throws Exception {
        Path fabric = resolve(stage, "boot");
        Path mixin = fabric.resolve("sponge-mixin.jar");
        Path embedded = Files.copy(mixin, boot.resolve("fabric-mixin.bin"));
        if (!MIXIN_SHA.equals(Hashing.sha256(embedded))) throw new IOException("Unexpected SHA-256: " + mixin);
        try (var jar = new JarFile(embedded.toFile())) {
            var license = jar.getJarEntry("LICENSE.txt");
            if (license == null) throw new IOException("Missing Mixin LICENSE.txt");
            try (var in = jar.getInputStream(license)) { Files.copy(in, boot.resolve("Fabric-Mixin-LICENSE.txt")); }
        }
        compile(stage, 25, List.of(stage, fabric.resolve("fabric-loader.jar"), mixin),
                "bundle/VanillaLauncher.java", "paper/PaperLauncher.java", "fabric/src");
        for (String lib : List.of("asm", "asm-tree", "asm-analysis", "asm-commons", "asm-util"))
            Files.copy(fabric.resolve(lib + ".jar"), boot.resolve(lib + ".bin"));
        compile(stage, 25, List.of(stage, vanilla), "nil/src");
        resource(stage, "fabric/fabric.mod.json");
        resource(stage, "nil/featurecreep.nilmod.css");
    }

    private void resource(Path stage, String name) throws IOException {
        Path source = root.resolve(name);
        Files.copy(source, stage.resolve(source.getFileName()));
    }

    private static void manifest(Path dir, Map<String,String> attributes) throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().putValue("Manifest-Version", "1.0");
        attributes.forEach(manifest.getMainAttributes()::putValue);
        try (var stream = Files.newOutputStream(dir.resolve("META-INF/MANIFEST.MF"))) { manifest.write(stream); }
    }

    private void modern(Path stage, Path data, Path game, Path vanilla, Path forge) throws Exception {
        Path libs = resolve(stage, "modern");
        Path carrier = stage.getParent().resolve("carrier");
        Path jars = Files.createDirectories(carrier.resolve("META-INF/jarjar"));
        Files.copy(libs.resolve("mixinextras-forge.jar"), jars.resolve("mixinextras-forge-0.5.5.jar"));
        Files.writeString(jars.resolve("metadata.json"), """
                {"jars":[{"identifier":{"group":"io.github.llamalad7","artifact":"mixinextras-forge"},
                "version":{"range":"[0.5.5,)","artifactVersion":"0.5.5"},
                "path":"META-INF/jarjar/mixinextras-forge-0.5.5.jar","isObfuscated":false}]}
                """);
        manifest(carrier, Map.of("FMLModType", "GAMELIBRARY", "Automatic-Module-Name", "asbestosstar.fc.forgedeps"));
        ZipTools.zipDirectory(carrier, data.resolve("forge-jarjar.bin"));
        compile(stage, 25, List.of(stage, libs.resolve("plugin-spi.jar"), forge.resolve("modlauncher.jar")), "sponge/src");
        service(stage, "org.spongepowered.plugin.discovery.PluginResourceLocator", "sponge.SpongeBridge");
        var cp = new ArrayList<>(List.of(stage, game, libs.resolve("paper-api.jar")));
        cp.addAll(files(libs, ".jar").stream().filter(path -> path.getFileName().toString().startsWith("adventure-")).toList());
        compile(stage, 25, cp, "paper/src");
        compile(stage, 25, List.of(vanilla), "paper/PaperMain.java");
        resource(stage, "paper/paper-plugin.yml");
    }

    void build() throws Exception {
        Path target = Files.createDirectories(root.resolve("target"));
        Path work = Files.createTempDirectory(target, "universal-");
        try {
            Path stage = work.resolve("stage");
            Path data = Files.createDirectories(stage.resolve("META-INF/featurecreep"));
            maven("generate-sources");
            maven("clean", "package");
            Path vanilla = Files.copy(artifact("-jar-with-dependencies.jar"), work.resolve("vanilla.jar"));
            String version;
            try (var jar = new JarFile(vanilla.toFile())) {
                var mf = jar.getManifest();
                version = mf == null ? null : mf.getMainAttributes().getValue("FeatureCreep-Target-Version");
            }
            if (version == null || version.isBlank()) throw new IOException("Missing FeatureCreep-Target-Version in vanilla JAR");
            maven("-Pforge", "clean", "package");
            Path game = artifact("-forge.jar");
            Path forge = hosts(stage);
            boot(stage, Files.createDirectories(data.resolve("boot")), vanilla);
            if (version.equals("26.3")) {
                Path api = resolve(stage, "plexus").resolve("plexus-lifecycle-api.jar");
                compile(stage, 25, List.of(stage, api), "plexus/src/FeatureCreepPlexus.java");
                Path helper = work.resolve("helper");
                compile(helper, 25, List.of(stage, game), "plexus/src/PlexusBootstrap.java");
                ZipTools.zipDirectory(helper, data.resolve("plexus.bin"));
                resource(stage, "plexus/plexus.mod.json");
            }
            if (version.equals("26.4.1")) modern(stage, data, game, vanilla, forge);
            Files.move(vanilla, data.resolve("vanilla.bin"));
            manifest(stage, Map.of("Automatic-Module-Name", "asbestosstar.fc.bridge.universal",
                    "Main-Class", "asbestosstar.fc.bridge.VanillaLauncher", "paperweight-mappings-namespace", "mojang",
                    "FeatureCreep-Bundle", "minecraft", "FeatureCreep-Target-Version", version));
            Path output = work.resolve("universal.jar");
            ZipTools.zipDirectory(stage, output);
            Files.move(output, target.resolve("universal.jar"), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            FileTrees.deleteRecursively(work);
        }
    }
}
