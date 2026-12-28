# The signing key

Android only updates an app with a copy signed by the same key. So this app has one key for good. **If it's lost, nobody can get another
update** without uninstalling the app first. If someone else gets it with its password, they can make updates that phones trust.

Test builds don't use it. Make it before the first public release, not sooner than you need it.

**Never paste the key or its password into a chat, an email, an issue, or a file in a repository.** The only place on the internet for
both is GitHub's secrets (step 4).

## 1. Make it, on Windows

You need Java's `keytool`. In PowerShell:

```powershell
winget install EclipseAdoptium.Temurin.21.JDK
```

Close PowerShell and open it again. Make a password in your password manager: 30 letters and numbers, with no spaces or symbols, which some of
these tools misread. Then:

```powershell
cd $HOME\Documents
keytool -genkeypair -keystore faya-spot-app.p12 -storetype PKCS12 -alias faya-spot -keyalg RSA -keysize 4096 -validity 18250 -dname "CN=Togetherings"
```

It asks for the password twice, and shows nothing as you type or paste. The key lasts 50 years. `CN=Togetherings` is public: it's in every copy of
the app and can't change.

## 2. Back it up

Keep three things apart, so that losing one account or one computer doesn't lose the key:

- **The key file,** `faya-spot-app.p12`, in a Google Drive folder that only you can open.
- **The key file again,** on a USB stick kept somewhere safe.
- **The password,** in your password manager. Not on the stick, and not in Drive.

Then check that both copies open, with the path to each:

```powershell
keytool -list -v -keystore "E:\faya-spot-app.p12"
```

## 3. Put its fingerprint in the repository

That last command shows a line that starts with `SHA256:`. It's public and safe to share. In
[`signing/release-fingerprint.txt`](../signing/release-fingerprint.txt), put it in place of `not made yet`, in a pull request. Releases stop if they're
ever signed with another key.

## 4. Give it to GitHub

In this repository's **Settings > Environments**:

1. Make a **New environment** called `release`.
2. Under **Deployment branches and tags**, choose **Selected branches and tags**, then add a rule for the **tag** `v*`. Only
   releases can then use the key, and pull requests can't.
3. Under **Environment secrets**, add `SIGNING_KEY_PASSWORD`: the password.
4. Add `SIGNING_KEY_BASE64`: the key file as text. This copies it, ready to paste:

   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("$HOME\Documents\faya-spot-app.p12")) | Set-Clipboard
   ```

GitHub never shows a secret again, so it isn't a backup. When both are in, copy something else, and delete the key file from
`Documents` (and from the Recycle Bin).

## If something happens to it

- **Lost, with no backup:** the app needs a new ID and a new key, and everyone installs it again.
- **Someone else may have it:** say so before the next release. Android 9 and later can move an app to a new key, signed for by the old
  one.
