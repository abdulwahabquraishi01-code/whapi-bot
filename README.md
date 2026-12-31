# Kinetix WhatsAgent Android

Native Android client built with Kotlin and Jetpack Compose.

## Project layout
- `app/`: Android application source, manifest, launcher icon, and Firebase Android configuration.
- `assets/kinetix-whatsagent-logo.svg`: source brand logo.
- `firestore.rules`: per-user channel document rules (deploy separately to the intended Firebase project).
- `.github/workflows/android.yml`: CI build for a debug APK.

## Requirements
- JDK 17
- Android SDK 35
- Gradle 8.9 (the GitHub Actions workflow installs this version)

## Build
```sh
gradle --no-daemon assembleDebug
```
APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Backend configuration
The app calls the Supabase project configured in `MainActivity.kt` and expects the deployed `whatsagent-api` Edge Function to implement authenticated connection list/create/disconnect routes. The connection manager backend changes must be deployed before those operations can work.

Only the Supabase public anon key belongs in the app. Never embed a Supabase service-role key or Firebase service-account JSON in an Android app.

## Firebase setup warning
The currently committed `app/google-services.json` identifies Firebase project `moneywise-a0506` and Android application ID `com.kinetixagent.android`. Replace it with a client configuration downloaded from the intended Kinetix WhatsAgent Firebase project before enabling production use. Do not upload service-account credentials.

Enable Email/Password Authentication and create the Firestore database in that same Firebase project. Review and deploy `firestore.rules` separately.

## WhatsApp connection status
QR and pairing-code connection are not implemented by this Android client. The backend currently reports that a supported WhatsApp transport is not configured. The app must not display a fake QR code or claim a device is connected.


## Official WhatsApp onboarding
See [docs/META_EMBEDDED_SIGNUP_SETUP.md](docs/META_EMBEDDED_SIGNUP_SETUP.md) for the supported Meta Embedded Signup architecture, required Meta approvals/secrets, and remaining integration steps. This project does not generate fake WhatsApp Web QR codes or emulate device sessions.
