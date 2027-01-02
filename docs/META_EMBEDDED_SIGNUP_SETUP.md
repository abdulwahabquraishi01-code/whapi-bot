# Official WhatsApp Business onboarding (Kinetix WhatsAgent)

## Important transport decision

Kinetix WhatsAgent uses Meta's supported WhatsApp Business Platform / Cloud API onboarding. It does not emulate WhatsApp Web, extract browser sessions, clone device credentials, or manufacture QR/pairing codes. A WhatsApp Web "Link a device" QR is not a general-purpose Cloud API connection mechanism.

Meta Embedded Signup is the supported onboarding flow for eligible Tech Providers, Tech Partners, and Solution Partners. It is a Meta-hosted authorization flow; it may include phone-number verification and Business Portfolio/WABA selection. It is not the same as scanning a WhatsApp Web QR.

## What is already in this repository

- Native Android app: `app/src/main/java/com/kinetix/whatsagent/MainActivity.kt`
- Supabase Edge Function source: `supabase/functions/whatsagent-api/index.ts`
- Authenticated, organization-scoped connection record CRUD.
- The API deliberately returns `whatsappTransport: not-configured`, `realQrAvailable: false`, and `realPairingCodeAvailable: false` until a real provider is configured.

## External Meta prerequisites

These are account/app approvals and credentials that cannot be created by code in this repository:

1. A Meta Business Portfolio and a Meta Developer app with the WhatsApp product.
2. A Facebook Login for Business Embedded Signup configuration and its Config ID.
3. The Meta App ID and App Secret, stored only as Supabase Edge Function secrets (never in Android or GitHub).
4. Required permissions and Meta App Review / Advanced Access for the intended Tech Provider or Solution Partner use case. Current Meta onboarding documentation identifies `business_management` and `whatsapp_business_management` for Embedded Signup; Cloud API messaging also requires the appropriate messaging permission.
5. An HTTPS origin/domain allowed in the Meta app configuration, plus a verified webhook callback.
6. A Meta-authorized business onboarding flow and test WABA/phone number for end-to-end verification.

## Planned secure integration sequence

1. The signed-in Android user opens the Kinetix onboarding page.
2. The page launches Meta Embedded Signup using the app's public App ID and Config ID.
3. The browser returns the authorization result and WABA / phone-number identifiers.
4. A Supabase Edge Function validates the signed-in user, exchanges the short-lived authorization code server-side using the App Secret, validates the resulting business assets, and stores encrypted/appropriately protected provider credentials server-side.
5. The Meta webhook verifies `X-Hub-Signature-256` and processes subscribed message/status events.
6. Messaging endpoints send only through the official Graph API, enforcing per-organization ownership, user consent, template rules, and rate limits.

## Required server-side configuration (not supplied yet)

- `META_APP_ID` — public identifier, but still configured server-side for consistency.
- `META_APP_SECRET` — secret; never expose to clients.
- `META_EMBEDDED_SIGNUP_CONFIG_ID` — Embedded Signup configuration ID.
- `META_GRAPH_API_VERSION` — pinned Graph API version supported by the Meta app.
- `META_WEBHOOK_VERIFY_TOKEN` — random verification secret.
- `META_WEBHOOK_APP_SECRET` — used to verify webhook signatures, or reuse the protected app secret as appropriate.

Do not put these values in source control, Android resources, Firebase client config, or chat messages. Add them using Supabase Edge Function Secrets after the Meta app is configured.

## Current completion status

The repository and API have the channel-management foundation only. Real Meta onboarding, token exchange, webhook subscription, phone registration, and send/receive messaging are not marked complete until the Meta prerequisites exist and an end-to-end test succeeds. No fake QR or connected status is displayed.

## Official references

- Meta Embedded Signup collection: https://www.postman.com/meta/whatsapp-business-platform/documentation/du6gzjv/embedded-signup
- Meta WhatsApp Cloud API collection: https://www.postman.com/meta/whatsapp-business-platform/documentation/wlk6lh4/whatsapp-cloud-api
- Meta WhatsApp Business Platform overview: https://www.postman.com/meta/whatsapp-business-platform/overview
