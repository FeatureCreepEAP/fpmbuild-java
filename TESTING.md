# Testing

FPMBuild requires JDK 25 for the production Maven build.

```sh
mvn clean test
```

The JUnit 5 suite covers spec parsing/macros/conditions, Maven and Gradle project discovery,
primary-JAR selection, JSON protocol behavior, and FPM/SFPM packaging.

For protocol smoke testing:

```sh
printf '%s\n' '{"id":1,"command":"capabilities"}' | java -jar target/fpmbuild-java-0.0.1-SNAPSHOT.jar agent --stdio
```

For Gradle projects, tests should include both Groovy and Kotlin DSL projects and at least one
multi-project layout with the wrapper in the parent directory.

`PackagingTest` checks that XML modules are packaged without rewriting the input JAR or synthesizing native loader descriptors.

## Gradle FCDependencies detection

`GradleProjectInspectorTest` covers the `com.asbestosstar.fcdependencies` plugin id, the Fabric Loom
migration flag, and the `supportsRunTasks` rule (true for 26.1.2 and newer, false for 26.1.1,
26.1 and 1.21.4, and false when no version is declared).
