# Ads and sponsors

Part of the [technical context](../tech-stack.md). Paths are relative to
[`app/src/main/java/com/kienhoang/dualsubreplay`](../../../app/src/main/java/com/kienhoang/dualsubreplay).

## Invariants

- Ads & sponsors (owner request 2026-10-25, [spec](../../specs/archive/2026-10-25-skip-ads-and-sponsors.md)): Settings → Ads & sponsors → Skip ads and Skip sponsors, both on by default. YouTube's ads still load; `WEB_AD_SKIP_SCRIPT` (`ui/AdSkipScripts.kt`) only mutes the page video and plays it at 4x while the player shows an ad, presses YouTube's own Skip and banner-close buttons (YouTube ignores a script's press of Skip, so the app also taps the shown Skip button with a real touch, only where `elementFromPoint` is that button, never the ad video), and gives the sound and speed back afterwards. Never block ad requests or edit YouTube's replies (the owner picked skipping over blocking). Sponsor parts come only from SponsorBlock (`data/SponsorSegments.kt`: `sponsor.ajay.app/api/skipSegments/<4 hex of the SHA-256 of the video ID>`, `sponsor` category only, in memory only, asked again up to 3 times after a failure and never in the way of the ad check; data CC BY-NC-SA 4.0, credited in `THIRD_PARTY_NOTICES.md` and the licence screen) and are jumped over once when the video plays into them; a seek into one keeps it unless Always skip sponsors (off by default, owner request 2026-10-25) is on.
