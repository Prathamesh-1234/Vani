# Layout and defensive security review

December 4, 2026 · Galaxy M35 and local Vani gateway

## Findings and fixes

| Area | Finding | Fix |
| --- | --- | --- |
| Attachment privacy | A selected file and its answer were visible to normal screen capture and Android's recent-app preview. | Apply Android's secure-window flag during attachment use. Clear the document answer when its file is removed or replaced. |
| Clipboard preview | Copying an answer could display it in Android's clipboard preview. | Mark answer clips as sensitive so Android can redact their preview. Copy and paste remain available. |
| App backup and transport | Android's backup opt-out did not specify transfer exclusions. The manifest did not expressly disable cleartext. | Exclude app data from backup and device transfer and explicitly disable cleartext HTTP for the Android app. |
| Gateway availability | An upstream JSON body was parsed without a byte limit. | Cap the streamed provider body at 512 KiB before parsing it. Keep provider failure details out of client responses. |

[Android clipboard handling](https://developer.android.com/privacy-and-security/risks/secure-clipboard-handling) · [Android backup and transfer rules](https://developer.android.com/identity/data/autobackup)

## Checks

- Reviewed the app's exported components, URI handling, per-app launch approval, attachment tool isolation, backup policy, and model log fields. Inspected the final APK manifest for cleartext and backup settings.
- Exercised six backend tests using loopback requests, mock providers, and a signed-token fixture. They cover authentication, consent, quota, bounded requests and responses, fixed providers, and redacted errors.
- All 49 Android unit tests and 19 M35 tests passed. The new device test confirms that attaching a file sets the secure-window flag and removing it clears that flag.
- The npm production dependency audit returned zero known advisories for the gateway lockfile.

The review covers source code, build artifacts, the Android test device, and the local gateway. Production ingress, live provider accounts, OEM backup migration, and a full third-party penetration test remain outside this evidence.
