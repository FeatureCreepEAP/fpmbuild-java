# FPMBuild Java

FPMBuild is heavily influenced by Red Hat’s `rpmbuild`.

FPMBuild Java is the Java 25 replacement for the old Ruby/JRuby FPMBuild implementation.
There is no JRuby runtime and no Ruby spec parser in the new tool.

## Requirements

- Java 25+
- Maven or Gradle only when the project being built needs it
- Maven/Gradle wrappers are preferred automatically when present

Build FPMBuild itself with:

```sh
mvn clean package
```

Run it with:

```sh
java -jar target/fpmbuild-java-12.4.jar help
```

or use `bin/fpmbuild` / `bin/fpmbuild.cmd`.

## Ruby compatibility

The old invocation remains accepted:

```sh
fpmbuild <fpmbuild-root> -ba SPECS/package.spec
```

The following legacy spec commands remain supported:

```text
buildfpm_maven <project>
buildfpm_gradle <project>
```

The new generic form is:

```text
buildfpm <project>
```

It auto-detects Maven or Gradle.

Unlike the old Ruby implementation, the Java implementation does not hard-code `fc5`.
Use `--dist`, `FPMBUILD_DIST`, or the current default `fc12`.

## Modern CLI

```sh
fpmbuild capabilities --json
fpmbuild inspect-spec --spec SPECS/foo.spec --root . --json
fpmbuild inspect-project --path SOURCES/my-mod --json
fpmbuild build-project --path SOURCES/my-mod --json
fpmbuild artifacts --path SOURCES/my-mod --json
fpmbuild inspect-jar --path SOURCES/my-mod --json
fpmbuild bytecode-context --path SOURCES/my-mod --json
fpmbuild build --root . --spec SPECS/foo.spec --json
```

### Building from a spec

The old style still works:

```spec
%build
cd %{?sources_location}/my-mod
mvn clean package
cd /dev/null
buildfpm_maven %{?sources_location}/my-mod
```

The Java builder also allows the build directive itself to build the project:

```spec
%build
buildfpm %{?sources_location}/my-mod --build
```

For Gradle, an explicit task can be supplied:

```spec
%build
buildfpm_gradle %{?sources_location}/my-mod --build --task clean --task shadowJar
```

## Better Gradle support

The Java implementation:

- detects `build.gradle` and `build.gradle.kts`
- recognizes Gradle multi-project settings files
- searches upward for `gradlew` / `gradlew.bat`
- prefers the Gradle wrapper over a system Gradle
- supports arbitrary `--task` arguments
- scans `build/libs` for actual produced JARs
- can find subproject JARs for aggregate projects
- deprioritizes `-plain.jar`
- excludes sources, javadocs, and test JARs from primary-artifact selection
- detects common Shadow and Loom build markers
- detects projects that reference FCDependencies

The package is created from the selected built JAR rather than assuming that
`build/classes/java/main` is the final product.

## Maven support

Maven projects are read from `pom.xml`, including group/artifact/version,
compiler release, packaging, wrapper presence, output JARs, and FCDependencies usage.
Maven wrapper scripts are preferred when present.

## AI-agent CLI

Run:

```sh
fpmbuild agent --stdio
```

The protocol is JSON Lines: one request object per line, one response object per line.
Build logs are written to stderr so stdout remains machine-readable.

Example request:

```json
{"id":1,"command":"inspect-project","params":{"path":"/work/mod"}}
```

Example response:

```json
{"id":1,"ok":true,"result":{"tool":"gradle","primaryArtifact":"/work/mod/build/libs/mod.jar"}}
```

`args` can also be supplied as a raw CLI-argument array:

```json
{"id":2,"command":"build-project","args":["--path","/work/mod","--task","build"]}
```

Useful agent commands are `capabilities`, `inspect-spec`, `inspect-project`,
`build-project`, `artifacts`, `inspect-jar`, `bytecode-context`, `build`, and `shutdown`.

## Future Java 25 Class-File API integration

FPMBuild now treats the Maven/Gradle project and its primary output JAR as first-class
objects. `bytecode-context` resolves the exact JAR, reports its SHA-256, class count,
class-file versions, FCDependencies usage, and whether `java.lang.classfile` is available.

No JAR mutation is performed yet. The intended future implementation is Java's
`java.lang.classfile` API with a copy-on-write workflow:

1. inspect the project and select the real built JAR;
2. record the input SHA-256;
3. create a transformed temporary JAR;
4. validate it;
5. atomically replace or publish it only if the original hash still matches.

This prevents an AI agent from accidentally editing a stale or unrelated artifact.

## Tests

JUnit 5 tests cover:

- spec parsing, `%ifos`, sections, and macro expansion;
- Maven project/JAR discovery;
- Gradle wrapper and artifact selection;
- JSON agent protocol primitives;
- FPM/SFPM packaging from a built project artifact;
- machine-readable capabilities.

Run on JDK 25 with:

```sh
mvn clean test
```

## Native loader metadata

Packaging preserves project-supplied descriptors but never generates native loader metadata or bridge classes. Use the universal platform wrapper for host integration.

### Nested GAME bundles in `%build`

```
cd %{?sources_location}/demo
# One combined release:
buildfpm --outer ../bridge/combined.jar --nested target/demo-game.jar

# Alternatively, separate host releases:
buildfpm --variant forge --outer ../bridge/forge.jar --nested target/demo-*-forge.jar --nested libs/helper.jar
buildfpm . --variant neoforge --outer ../bridge/neo.jar --nested target/demo-*-neoforge.jar
```

Build inputs first. Bundle mode takes an optional source project (default: current directory, or SOURCES at the spec build root). It skips project artifact selection, automatic builds and SuperInjection. All JAR paths are absolute or relative to the current `%build` directory, not the project argument. A glob in the final path component must match exactly one file. Use one `--outer` for the early-service JAR and one `--nested` per GAME JAR. Payload basenames must match `[A-Za-z0-9][A-Za-z0-9._+-]*[.]jar` and be unique ignoring case. The outer manifest and services remain at top level. Unmodified payloads and a UTF-8 `game.list` (one basename per line in declaration order) go under `META-INF/featurecreep/`.

Omit `--variant` for the standard filename `<name>-<version>-<release>.noarch.fpm.jar`. Use a distinct variant for each additional output to avoid overwriting files. `--variant` adds `-NAME` before `.noarch` to the BUILD ZIP, FPM and SFPM filenames. Install **only** `FPMS/<name>-<version>-<release>[-<variant>].noarch.fpm.jar`, an identical copy of the FPM. Source packages include the spec and selected source tree, not external bridge sources.

### Minecraft spec commands

`build_universal BRIDGE MODULE` builds the Minecraft Maven module and compiles the host services into `BRIDGE/target/universal.jar`. Pass this file to `buildfpm --outer` and the Forge classifier to `--nested`. Build sequentially when sharing a bridge directory.

`tutorial_packaging resolve MODULE` runs Maven dependency preparation before a normal `buildfpm_maven` build. `tutorial_packaging installable FILE.fpm` produces the installable `.fpm.jar` after packaging. Use project-relative paths with forward slashes. The project wrappers in `bin/project` require JDK 25 and Maven.

## Branch and release policy

`main` tracks the current Extended Support Release (ESR). Like Firefox, we maintain a stable release line alongside ongoing development. Every eighth major version starting with 4 is an ESR: 4, 12, 20, 28, 36, and so on.

ESR point releases, such as 12.4, backport bug fixes from `nightly`. They generally do not include new features. Test ESR fixes on `main`.

`nightly` is the development branch for new features and fixes. Major versions between ESRs, including 13, are nightly releases. Target new features at `nightly` and identify fixes suitable for backporting to `main`.

See [BRANCHES.md](BRANCHES.md).

## Publishing a release

With JDK 25, run `mvn clean verify`. Commit the release version in `pom.xml`, then push a matching numeric tag (for example, `v12.4`). The GitHub Actions workflow runs the tests and uploads the executable JAR, sources, Javadoc, and POM to GitHub Releases. No Sonatype credentials or signing keys are needed.
