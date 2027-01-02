# Releases

## Before the first public release

These can't change once people have the app, or only by asking everyone to install it again:

- [ ] **The app ID:** `applicationId` in `app/build.gradle.kts`.
- [ ] **The signing key:** made, backed up in two places, and in GitHub ([signing-key.md](signing-key.md)).
- [ ] **The same key everywhere.** When the app is set up on Google Play, choose to **use your own key** and give it this one. By default Google
      makes another, and then the Play copy and the copy from a box can't update each other.

These are better settled first, but can change later:

- [ ] **Google's developer registration.** From 2027, phones with Google's services make people go through extra steps for apps from developers
      who haven't registered.
- [ ] **A real test** with a box, on a few different phones ([testing.md](testing.md)).
- [ ] **The mascot's licence,** before F-Droid. Its main store marks apps whose pictures aren't free to reuse, and the MIT licence doesn't cover our
      logos.
- [x] **A privacy policy:** `faya.spot/site/app/privacy`, with a link in the app. Google Play's form asks for its address too.

The name, the icon, the words, and the oldest Android it runs on can change at any time.

## Publishing one

1. Check that `VERSION` and the CHANGELOG are right on `main`. Each release's version must be higher than the last.
2. In GitHub's **Releases**, draft a new release with the tag `vX.Y.Z`, the same as `VERSION`, and publish it.
3. The Release workflow builds the app, signs it, and attaches `faya-spot-app-X.Y.Z.apk` with its checksum. If the key isn't in GitHub yet, it
   stops and says so.

## Building the same file as we do

F-Droid builds apps from their code. It can give people our copy, with our signature, only if its own build matches
([F-Droid's page](https://f-droid.org/docs/Reproducible_Builds/)). So:

- The build tools' versions are all named: Gradle and its checksum (`gradle/wrapper/`), the Android Gradle plugin (`build.gradle.kts`),
  and the SDK's build tools (`app/build.gradle.kts`). Releases use JDK 21.
- Nothing about the computer, the time, or the copy of the repository goes into the file, and neither does Google's encrypted list of parts.
- Releases are signed with `apksigner` from build tools 34. F-Droid's page says it can't copy signatures from newer ones.

To check a release yourself: check out its tag, run `./gradlew assembleRelease`, and compare what's in your copy with what's in ours. Only the
signature is different.
