# Play release candidate for production review

The owner requested reducing Play rejection risks before applying for production. This proposal
keeps GitHub features unchanged. Do not release until closed testers have exercised the changes.

## Acceptance criteria

- Play uses on-device translation, even on upgrade or settings restore. Block unofficial translation
  and speech requests, generative AI requests and lyrics lookup. Keep device OCR and local study.
- Omit the assistant and its actions from Play. Do not use external email as a substitute for
  in-app AI reporting. Reconsider AI after adding in-app reporting, moderation and reviewer access.
- Stop re-requesting caption URLs in Play. Keep player-loaded captions and transcript panel fallback.
  Verify replay, late captions and missing-caption behavior on real videos before shipping.
- Check build selection, release guards and documentation. Review listing and data disclosures
  against the artifact. No signing, publication, automatic submission or new tracking.

## Release

Propose a minor release after review. Do not change version numbers here. Verify upgraded users
can access local vocabulary and manage existing data. Keep the active listing accurate until rollout.

## Verification and boundaries

- The Play flag controls selection, settings, assistant availability and request boundaries.
  Shared code can remain in the bundle. The DEX check rejects the specific caption retry script.
  CI must build the Play variant. The normal PR preview APK exercises GitHub behavior.
- Local tools passed 248 Python tests. Standalone Kotlin/JUnit ran five translation tests with
  a debug build constant and explicit Play inputs. Android Gradle plugin resolution failed locally.
- Test a clean install and an upgrade from the previous Play build. Try a previously online-only
  target, restored settings, a saved key, a song, missing captions, OCR, offline translation
  after model download, accessibility and saved-word transfer. Observe network destinations
  without recording user content. Confirm older stored data remains manageable.
- This does not establish rights to use YouTube page data. Verify permissions and terms before
  release. Do not advertise universal caption availability or a specific language count.

## Flashcard media

A separate recorder can export the video soundtrack, frames or thumbnails to a flashcard. Disable
that recorder and media export in Play, including old settings and the listening card front.
Preserve word pronunciation via device voices, user text, study tools, OCR and GitHub behavior.

## Dictionary loader regression from release CI

The German loading test observed two revisions for one load. If a second caller sees no value and
the first worker finishes before that caller acquires the loading flag, check the result again
after acquisition. Keep legitimate reloads after a memory release and retries after asset changes.
Test the interleaving by completing the worker during another caller's generation check.
