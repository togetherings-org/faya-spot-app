# <img src="https://faya.games/brand/faya-mascot-rounded.svg" alt="" width="32" height="32"> Faya Spot app

An Android app that opens a [Faya Spot](https://github.com/togetherings-org/faya-spot) over its own Wi-Fi, while the phone
keeps its mobile data for everything else.

A Faya Spot's Wi-Fi has no internet, so phones keep using mobile data and never find the box. Without this app, people
turn mobile data off first, and WhatsApp and everything else stops until they turn it on again. The app is optional: the
box works in any browser, as before.

- **What it does:** it finds the box, and shows its pages. That's all: no ads, no tracking, and no account.
- **What it asks for:** nothing. Android gives it the network permissions it needs without a question.
- **Phones:** Android 7 and later. It's under 1 MB, with no libraries.
- **What's next:** in the [issues](https://github.com/togetherings-org/faya-spot-app/issues).

## Try a test build

Every pull request has one, for a month:

1. On the phone, signed in to GitHub, open the pull request's **Checks** tab, then **Check**.
2. Under **Artifacts**, get `faya-spot-app-test.apk` and install it. Android asks you to allow your browser to install apps
   the first time.

It's called **Faya Spot test**, and has its own place on the phone beside the real app.
[`docs/testing.md`](docs/testing.md) says what to try.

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
