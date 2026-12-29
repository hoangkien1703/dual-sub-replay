# Saving an AI key no longer closes the app

## Status

Implemented

## Context & goals

- Problem / trigger: [issue #616](https://github.com/hoangkien1703/dual-sub-replay/issues/616): on an OPPO CPH2159 with
  Android 13, version 1.13.5 closed with `InvalidKeyException` from the Android Keystore when an AI key was saved.
- Cause: reading a saved key caught the Keystore's failures, but saving one (`AiKeyStore.add`, `AiSearchKeyStore.save`)
  did not. Why that phone's Keystore refuses can't be seen in the report, so the fix covers any refusal.
- Goals: the app stays open, says what happened, and the person can add the key again. Nothing else saved is lost.
- Non-goals: storing a key unencrypted when the phone can't encrypt it; changing keys already saved.

## User-visible behavior & invariants

- Before: the app closed when the phone refused to lock a pasted or typed key.
- After: a second Keystore key (`dualsub_ai_api_keys_spare`) is tried. When both are refused, the key is not saved and
  the key page says "This phone couldn't lock the key safely, so it wasn't saved. Restart the phone, then paste the key
  again." The other saved keys and the web search choice stay as they were.
- A saved key the phone refuses to open is kept, since it may open after a restart. Only a key that can never be opened
  again is removed, as before. Pasting the refused key again replaces it.
- Invariant (`docs/project/areas/ai.md`): keys are always encrypted with an Android Keystore key and never backed up.

## Plan

1. `KeystoreSecretCipher` turns every kind of Keystore failure into `KeystoreRefusedException`.
2. `SpareKeyCipher` tries the first key, then the spare one; the first key is never deleted or replaced.
3. `AiKeyAdded.NotSaved` and `AiAssistantUiState.keyNotSaved` carry the failure to the key page.

## Acceptance criteria

- [x] Saving a key on a phone whose Keystore refuses doesn't throw, stores nothing and shows the message.
- [x] Keys saved before stay saved and readable; a retry works.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit | `AiKeyStoreTest`, `AiAssistantControllerTest`, `AiWebSearchTest` pass | CI |
| Device | `AiAssistantPanelUiTest` shows the message, then saves the key on a retry | CI virtual phone |
| Manual | An AI key saved in the version before still answers; adding and removing a key works | Real phone |

## Release intent

`release:patch` (reaches APK, no label).
