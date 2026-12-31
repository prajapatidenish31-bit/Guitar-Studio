# Guitar Studio

Android guitar practice and music utility app.

## Features
- Synthesized guitar notes and string play
- Chord mode and solo mode
- Acoustic/electric tone options and effects
- Tuning reference
- Metronome
- Local audio file picker and player
- Background video on the home screen
- Google Mobile Ads with Google UMP consent flow
- Privacy Policy and ad privacy choices (when required by UMP)

## Build details
- Application ID: `com.guitarstudio.app`
- Version name: `1.2`
- Version code: `3`
- Minimum Android: API 23
- JDK 17 / Gradle 8.7

## Release signing
The release workflow reads these GitHub Actions secrets:
- `RELEASE_KEYSTORE_BASE64`
- `RELEASE_STORE_PASSWORD`

The keystore is decoded only inside the GitHub Actions runner and is not committed.
The key alias is `guitarstudio`; the key password is currently configured to use the same value as `RELEASE_STORE_PASSWORD`.

## Required publisher setup
1. Add the two signing secrets under repository Settings → Secrets and variables → Actions.
2. Replace [ADD_SUPPORT_EMAIL] in the app support screen and docs/privacy.html with a monitored support address.
3. Configure and publish the appropriate privacy messages in the AdMob Privacy & messaging area.
4. Verify rights for the bundled home_background.mp4 before distribution.
5. Confirm the app's actual data practices and complete Uptodown's privacy/data disclosures accurately.

## Privacy Policy
Published page: https://prajapatidenish31-bit.github.io/Guitar-Studio/privacy.html

## Important
The Song Player opens an audio document selected by the user through Android's system picker. The current app does not upload selected songs or convert full songs into guitar arrangements.

## Build note
A fresh Android build is requested after the in-app Privacy Policy update.
