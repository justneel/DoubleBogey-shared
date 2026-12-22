# Double Bogey shared

The Kotlin code that Double Bogey's apps and server tools have in common. It's a Kotlin Multiplatform module with a JVM target and no Android dependencies.

It holds the course and round models, the OpenStreetMap parser and Overpass client, geometry, the hole layout, the round rules, club suggestions, the handicap estimate, and the client for the course API.

## Use it

Other repositories include this one as a Git submodule in a folder named `shared`, and add it to their Gradle build with `include(":shared")`. `settings.gradle.kts` and `gradle/` here are only used when you build this repository on its own. As a submodule, it takes its library versions from the outer build's version catalog, so that catalog needs every entry listed in `gradle/libs.versions.toml`.

## Run the tests

```bash
./gradlew jvmTest
```

## Change it

1. Commit and push the change here first.
2. In each repository that uses it, update the submodule and commit the new version:

   ```bash
   git submodule update --remote shared
   ```

Course shapes in the test data are © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), ODbL.
