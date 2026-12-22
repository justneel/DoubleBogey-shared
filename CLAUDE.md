# Double Bogey shared

Pure Kotlin logic shared by the Double Bogey apps and server tools, included in their repositories as a Git submodule at `shared/`.

- Keep it free of Android, so iOS can reuse it.
- Keep code that only one repository needs in that repository, not here.
- Round and layout rules are pure functions, tested without a device: `./gradlew jvmTest`.
- A new library needs an entry in `gradle/libs.versions.toml` here and in the catalog of each repository that includes this one.
- `src/jvmTest/resources/api` holds the course API's real answers. Renew them when the API's JSON changes.
- Write docs in plain, direct sentences: second person, active voice, no hype words.
