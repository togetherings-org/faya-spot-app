# <img src="https://faya.games/brand/faya-mascot-rounded.svg" alt="" width="32" height="32"> Faya Spot app

An Android app that opens a [Faya Spot](https://github.com/togetherings-org/faya-spot) over its own Wi-Fi, while the phone
keeps its mobile data for everything else.

A Faya Spot's Wi-Fi has no internet, so phones keep using mobile data and never find the box. Without this app, people
turn mobile data off first, and WhatsApp and everything else stops until they turn it on again. The app is optional: the
box works in any browser, as before.

- **What it does:** it finds the box, or joins its Wi-Fi when you press a button, and shows its pages. That's all: no ads, no tracking, and
  no account.
- **What it asks for:** no permissions. Android only asks whether it may join the box's Wi-Fi, after someone presses the button.
- **Phones:** Android 7 and later, and 10 for the button. It's under 1 MB, with no libraries. In English and French.
- **What's next:** in the [issues](https://github.com/togetherings-org/faya-spot-app/issues).

## Try a test build

GitHub makes one for every change, and keeps it for 30 days. On the phone, in a browser that's signed in to GitHub:

1. Open this repository's [**Check** runs on `main`](https://github.com/togetherings-org/faya-spot-app/actions/workflows/check.yml?query=branch%3Amain).
   They're also under the **Actions** tab. For a change that isn't merged yet, open its pull request, then **Checks**, then **Check**.
2. Open the newest one with a green check mark.
3. Scroll down to **Artifacts**, and tap `faya-spot-app-test.apk`.
4. Open the file to install it. The first time, Android asks you to allow your browser to install apps.

If nothing from the last 30 days is there, open the newest run and choose **Re-run all jobs**, or press **Run workflow** on the page
in step 1.

It's called **Faya Spot test**, and has its own place on the phone beside the real app. **A newer test build installs over the old one,**
with no need to uninstall, and people stay signed in. [`docs/testing.md`](docs/testing.md) says what to try.

## Build it

With JDK 21 and the Android SDK (Android Studio has both):

```sh
./gradlew assembleDebug
```

The app is in `app/build/outputs/apk/debug/`. On Windows, it's `gradlew.bat assembleDebug`.

## More

- [`docs/design.md`](docs/design.md): how it works, what's decided, and what it can't do yet.
- [`docs/testing.md`](docs/testing.md): what GitHub tests, and what to try on a real phone.
- [`docs/signing-key.md`](docs/signing-key.md): making the release key, and keeping it safe.
- [`docs/releases.md`](docs/releases.md): publishing a release, and what must be settled before the first one.

## Licence

[MIT](LICENSE), apart from the mascot, which is one of our [logos](https://github.com/togetherings-org/togetherings-org.github.io/tree/main/site/brand).

---

A project by [Togetherings](https://github.com/togetherings-org).
