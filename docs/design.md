# How the app works

## The problem

A Faya Spot's Wi-Fi has no internet. Android checks for that, keeps mobile data as the phone's main connection, and sends every app's
traffic there, so `faya.spot` opens the public help page and not the box. A website can't change that, but an app can choose
its own network.

## The way it works

1. **Ask for a Wi-Fi network** (`BoxFinder.start`). `ConnectivityManager.requestNetwork` with only "Wi-Fi" in the request gives the
   Wi-Fi the phone is on, with or without internet. Asking also stops Android from dropping a Wi-Fi it has no other use for.
2. **Bind the app to it** (`BoxFinder.look`). `bindProcessToNetwork` sends everything in this app over that Wi-Fi, looking up names
   too. No other app is touched. The app's pages can't load anything until the next step has found a box.
3. **Look for a box on it** (`BoxFinder.isBox`). It asks for `/home/menu.json` over that network, as the public help page does. It tries
   `faya.spot`, `10.10.10.10`, and `faya.local` at once and takes the first of them, in that order, that answers as a box.
4. **Open the box's pages** in Android's own web view, which follows the app's network.

**When the Wi-Fi goes,** the app stays bound to it, so pages can't load anything. That's on purpose: unbound, the page someone is
on would send its next request, with what they typed, over mobile data to the public `faya.spot`. When a Wi-Fi comes
back, the app binds to it and looks for the box again. It has to bind first: an app that's bound to a network that's gone can't open any
connection, even one that names another network. Until it finds a box there, the pages are held (`setBlockNetworkLoads`), since it may be
a Wi-Fi with internet.

### Joining the Wi-Fi

From Android 10, **Connect to Faya Spot** joins the box's Wi-Fi without the phone's settings (`BoxFinder.join`). It asks Android for the
open Wi-Fi called "Faya Spot" (`WifiNetworkSpecifier`), a box's name for its Wi-Fi unless its owner changes it.

- **Only when someone presses the button** (decided). The app never joins by itself, not even a box it knows. When the Wi-Fi goes, the
  app lets go of its request, because Android could otherwise join or ask again later.
- **Android asks first,** and the app can't skip that. On newer Androids it may ask only the first time.
- **The Wi-Fi is only for this app.** Android gives it no internet and hides it from other apps, so there's no question about a Wi-Fi
  with no internet. Android also stops looking for other Wi-Fi, so the phone shouldn't go back to a home Wi-Fi while the app is open.
- **The phone leaves it when the app closes,** and goes back to its own Wi-Fi. A browser can't use this Wi-Fi.
- **The phone's own Wi-Fi, meanwhile:** up to Android 11, and on later phones that can only be on one Wi-Fi, the phone leaves it.
- **A Wi-Fi that was joined in the settings** works as before. The button only shows while there's no box.
- **No location.** To learn which box's Wi-Fi it was, the app would need the phone's location, so it doesn't. It learns that from the box
  itself later (#3).
- **With Wi-Fi off,** Android refuses at once, and an app can't turn it on, so the button opens the phone's Wi-Fi settings.
- **A box whose Wi-Fi has a password or another name** needs the settings. So do all boxes before Android 10. When the button finds nothing,
  the app says that the name may be different, and offers the settings. Once the phone is on a box's Wi-Fi, the app finds the box
  whatever the Wi-Fi is called.

We read this in Android's source (LineageOS's copy of `WifiNetworkFactory` and `ClientModeImpl` for Android 10, 11, 13, and 16, December
2026). `tests/emulator.py` tries it on Android 11 and 16, with the phone's location off.

### Names

The web view looks names up on the network the app is bound to. We read this in the source, since it's the part most likely to go
wrong (December 2026):

- Newer web views on Android 10 and later use `android_res_nquery` without naming a network (Chromium's
  `dns_platform_android_attempt.cc`), and don't fall back to another way.
- Android then uses the app's own network, if it's bound to one (`getNetworkForResolv` in netd's `NetdClient.cpp`).

`tests/emulator.py` checks that it's still true: its pretend box is only in the Wi-Fi's DNS.

**Private DNS:** if someone chose a provider in their settings, Android sends every lookup there, and a box's Wi-Fi can't reach it. The app
then finds the box by its number (`10.10.10.10`). Some apps on the box only let people sign in at a name, so if nothing answers at
all, the app says to set private DNS to Automatic.

**VPN:** most don't let apps go around them, so the app says to turn the VPN off.

## Decided

- **Plain Java, no libraries.** The app is one screen. Without AndroidX it stays under 1 MB, starts quickly on phones with 1 GB of
  memory, and is easy to build the same way twice.
- **Android 7 (API 24) and later.** Low-end phones we care about have Android 8.1 (Go).
- **It targets Android 16 (API 36).** From API 37, an app must ask people for a "local network" permission before it can reach a box
  ([Android's page](https://developer.android.com/privacy-and-security/local-network-permission)). Google Play asks for a newer
  target about once a year, so that question has to come at some point, with a sentence that says why.
- **Plain HTTP only for a box's own names** (`network_security_config.xml`). A box can't have HTTPS.
- **The app saves files itself** (`FileSaver`), since Android's downloader runs outside the app and would look for the box on mobile
  data. People choose the place, which needs no permission and also works for a memory card.
- **Pages' own files:** the PDF tools make files in the page (`blob:` addresses), which web views can't save. `assets/page.js` hands them to
  the app in parts.
- **No backup:** Android would copy people's sign-ins to the box into their Google account.
- **English and French.** It follows the phone's language, and English is for every other one. From Android 13, people can choose the app's
  language in its settings. The French has the same words as the French pages at `faya.spot`.
- **Links to the internet leave the app,** and open in the phone's browser over mobile data.
- **A link can name the app that opens it** (`intent://`), which is how a box's app store hands its address to F-Droid. The app takes only the
  address and the app's name from it. F-Droid can't use a Wi-Fi that this app joined, so the store's page says to join it in the
  phone's settings and turn off mobile data.
- **The privacy policy is a link,** at the bottom of the app's own screens, to the page at `faya.spot/site/app/privacy` (faya-spot's
  `docs/app-page.md`). Google Play asks for one inside the app.
  - It opens in the phone's browser, over mobile data. On the box's Wi-Fi, `faya.spot` is the box, which has no copy, so with mobile
    data off the app says to turn it on.
  - It starts with `http://`, as every link to `faya.spot` must. The page is the same either way.

## Can't do yet

- **Tell one box from another,** by name or for sign-ins ([#3](https://github.com/togetherings-org/faya-spot-app/issues/3)). A sign-in from one box is sent
  to the next, since they share an address.
- **Tell a real box from a fake one** ([#4](https://github.com/togetherings-org/faya-spot-app/issues/4)). A browser can't either.
- **Other Internet-in-a-Box servers** may open, but nobody has tried
  ([#5](https://github.com/togetherings-org/faya-spot-app/issues/5)).
- **Save while closed.** A file stops saving if Android closes the app.
- **Save files that a form sends back,** or files made inside a Kolibri lesson's frame.
- **iPhones.** They'd need an app of their own.
