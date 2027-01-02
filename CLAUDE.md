# Notes for working on this repository

- An Android app that opens a Faya Spot (togetherings-org/faya-spot) over its Wi-Fi while everything else on the phone stays on
  mobile data. How it works, and why, is in `docs/design.md`: read it before changing `BoxFinder` or `MainActivity.holdPages`.
- **Plain Java, and no libraries,** not even AndroidX. It keeps the app small and quick on phones with 1 GB of memory, and the
  build easy to repeat. Adding one is the owner's decision.
- **Only this app's traffic goes over the Wi-Fi.** Never ask for a permission that touches the phone's other apps or its settings.
- **Never let a page load, or a file save, unless the app is bound to a Wi-Fi with a box on it,** and never unbind it: requests, with
  what someone typed, would go to the public faya.spot. While the app looks for a box, `holdPages` stops them.
- **The app joins a Wi-Fi only when someone presses Connect,** never by itself (`BoxFinder.join`).
- **What the app does must match its privacy policy** (faya-spot's `site/site/app/privacy`), such as never asking for location.
- **The app ID (`spot.faya.app`) and the release key never change** once the app is out. `docs/releases.md` has everything that's
  fixed by the first release.
- **No keys or passwords in the repository,** in workflow logs, or in a chat. `signing/test-builds.p12` is public on purpose and signs
  test builds only. Never ask the owner to paste the release key or its password anywhere but GitHub's secrets.
- **Every release must build to the same file for anyone** (F-Droid checks). `check.yml` builds it twice and compares.
- Hosts a box answers to are in `Box.HOSTS` and `res/xml/network_security_config.xml`. A test checks that they're the same.
- Tests: `docs/testing.md`. `tests/emulator.py` tries the app with a pretend box and mobile data on. Add to it for anything
  that depends on Android itself.
- Words people see: plain words, sentence case, active voice, and the Oxford comma in English lists. They're all in
  `res/values/strings.xml`, and in French in `res/values-fr`: change both together. Never add a language without asking the owner.
- Never a generic flame icon: only the mascot from faya-spot's `files/home-icons/faya-spot-logo.svg`.
- **This project's `status` issue has only its version, what's next, and what's done**, in under 2,000 characters.
  Anything still to do gets its own issue, and reference goes in `docs/` (togetherings-org/plans' README, "Current progress").
- **New issues** get the labels in togetherings-org/plans' README: `planned` or `idea`, `from-owner` or `from-claude`,
  and a kind when one fits (`bug`, `accessibility`, `translation`, `documentation`, `help wanted`).
- **Test pictures never go in the repository** (`pictures/`, `screenshots/`).
- Every change: add to the CHANGELOG. The version (`VERSION`) changes only in the first pull request after a release is
  published. Later pull requests add to that version's section (a plain `## X.Y.Z` heading).
- Changes reach `main` through pull requests whose **Checks passed** job is green. The owner merges, and publishes releases
  (tag `vX.Y.Z`). The Release workflow then attaches the app. Never push to `main`.
