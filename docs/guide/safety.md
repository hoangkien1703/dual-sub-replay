# Safety and privacy

Who builds DualSub Replay, how to check that your APK is the official one, and what the app sends where. Back to the
[README](../../README.md).

## Is it safe?

- **Verified developer.** The developer, Kien Hoang, is verified through Google's [Android developer verification](https://developer.android.com/developer-verification): Google checked the developer's identity, and the app's package name (`com.kienhoang.dualsubreplay`) and signing key are registered to that account. This checks who publishes the app; it is not a review of the app itself.
- **One signing key for every release.** Every official APK is built by [GitHub Actions](../../.github/workflows/release-on-main.yml) from the public code in this repository and signed with the same key. The release job refuses to publish an APK signed with any other key, and Android refuses to install an update signed with a different key over the app you already have. Each release also includes a `DualSub-Replay.apk.sha256` checksum.
- **Open source, no ads, no tracking.** The source code is public here under the [MIT license](../../LICENSE). There is no account, and no ads, analytics or tracking SDKs. See [Privacy](#privacy) for what the app sends and where.

### Check that an APK is official

Compare its signing certificate with this SHA-256 fingerprint:

```text
F6:64:08:5B:13:6E:1F:AC:D9:3F:E0:AB:89:73:48:D3:39:3C:CC:5E:8E:D3:91:93:FA:6D:F3:8C:2B:2A:11:6C
```

On a computer with the Android SDK, run `apksigner verify --print-certs DualSub-Replay.apk` and look at the `certificate SHA-256 digest` line (the same value, in lowercase without colons). On a phone, an app such as [AppVerifier](https://github.com/soupslurpr/AppVerifier) shows the fingerprint of an installed app.

Some phone makers' installers show their own "unverified app" warning for any app from outside their app store. That check is separate from Google's developer verification.

## Privacy

No account or API key is required, and the app has no analytics or advertising SDKs. The optional AI assistant sends nothing until you add your own key and ask it something; questions then go to the AI service you chose. YouTube receives the same page, player and caption requests as a normal visit. By default the app sends subtitle text to Google Translate (online) for better translations. Turn off Settings → Translation → Google Translate (online) to translate on the device instead: ML Kit downloads only the language models you use, then translates on the device. Settings, saved words, and progress stay in local app storage. See [PRIVACY.md](../../PRIVACY.md) for details.
