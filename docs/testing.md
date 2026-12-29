# Testing

## What GitHub tests

On every pull request (`.github/workflows/check.yml`):

- **Unit tests** (`app/src/test/`): which pages count as a box's, and file names.
- **Android's own checks** (lint), with every warning an error.
- **The same file twice:** two release builds from two folders must match.
- **On emulators** with Android 8.1, 11, and 16 (`tests/emulator.py`): the emulator's Wi-Fi gets a pretend box and no internet, and its
  mobile data can't reach the box. The app must open the box anyway, save files, go back, and say when the Wi-Fi is gone. Its pictures are
  in the run's artifacts.

An emulator isn't a real phone: phone makers change how Wi-Fi without internet behaves, and Samsung is one of them.

## On a real phone, with a real box

**Leave mobile data on the whole time.** Note the phone and its Android version with what you find.

1. Join the box's Wi-Fi. If the phone says that it has no internet, choose to stay connected.
2. Open **Faya Spot test**. The box's home page should open in a few seconds.
3. Send a WhatsApp message to someone. It should go at once.
4. In the app, open Kolibri and start a lesson, then play a video and make it fill the screen.
5. Sign in to Kolibri, then open Calibre Books and use "Sign in with Kolibri".
6. Get a book, and save a file from the PDF tools. Open both from the message at the bottom.
7. In Nextcloud, upload a photo from the phone.
8. Turn the Wi-Fi off, wait for the message, and turn it on again. The page should come back.
9. Use the phone for something else for 10 minutes, then go back to the app.
10. Turn the Wi-Fi off, open the app, and press **Privacy policy**. It should open in the phone's browser.

If the home page doesn't open, say which screen shows, and whether `http://10.10.10.10` opens in Chrome with mobile data **off**.
That tells a problem with the app from one with the Wi-Fi.
