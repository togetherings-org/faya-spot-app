# Keys

- **`test-builds.p12`** signs test builds only. It's public on purpose, and so is its password (in `app/build.gradle.kts`), so every
  test build can update the last one. Test builds have their own ID, `spot.faya.app.test`, so nothing signed with
  this key can pass for the real app's update.
- **The release key is never here.** [`docs/signing-key.md`](../docs/signing-key.md) says how to make it and where it goes.
- **`release-fingerprint.txt`** is the release key's fingerprint, which is public. The Release workflow stops if a release was
  signed with any other key.
