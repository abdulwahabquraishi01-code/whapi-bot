# Kinetix WhatsAgent Android

Native Android client built with Kotlin and Jetpack Compose.

## Project layout
- `app/`: Android application source, manifest, launcher icon, and Firebase Android configuration.
- `assets/kinetix-whatsagent-logo.svg`: source brand logo.
- `firestore.rules`: per-user channel document rules (deploy separately to the intended Firebase project).
- `.github/workflows/android.yml`: CI builds debug and release-candidate APKs and uploads both artifacts.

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

## Device pairing and WhatsApp transport

The app includes an 8-digit, five-minute **Kinetix app-device pairing** flow with a Kinetix QR deep link, approval, status refresh, and revoke. This pairs Kinetix app installations only; it does not authenticate a WhatsApp account.

The WhatsApp connection records, phone-number-to-agent selection, and WhatsApp Web browser shortcut are present, but no WhatsApp account is connected by those actions. The API intentionally reports `whatsappTransport: not-configured` and does not fabricate a WhatsApp QR or pairing code.

## Production prerequisites

- Replace `app/google-services.json` with the client configuration from the intended Kinetix Firebase project. The currently committed file points to `moneywise-a0506`; this is a known configuration blocker for production.
- Enable Firebase Email/Password and Google sign-in in that Firebase project, and deploy/review `firestore.rules`.
- Configure the Supabase database and required Edge Function secrets, including the Groq key, in Supabase. Never put service-role or provider secrets in the Android app or GitHub source.
- Configure Meta WhatsApp Business Platform onboarding, a verified business/phone number, and server-side credentials before enabling real WhatsApp messaging.

## Official WhatsApp onboarding
See [docs/META_EMBEDDED_SIGNUP_SETUP.md](docs/META_EMBEDDED_SIGNUP_SETUP.md) for the supported Meta Embedded Signup architecture, required Meta approvals/secrets, and remaining integration steps. This project does not generate fake WhatsApp Web QR codes or emulate device sessions.
