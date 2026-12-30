# Kinetix WhatsAgent setup

## Runtime and deployment

- Vercel project: `whapi-bot`
- Deploy branch: `codex/whatsagent-api-foundation`
- Node.js runtime: `24.x`
- API routing: `api/index.js` plus `api/[...route].js`; business handlers live under `lib/routes/`.
- The API router is designed to keep the Vercel Hobby deployment below the 12 Serverless Function limit.

## Required Vercel environment variables

Configure these in Vercel Project Settings → Environment Variables. Never commit their values or send them in chat.

| Variable | Required for | Value |
| --- | --- | --- |
| `FIREBASE_SERVICE_ACCOUNT` | Firebase Admin authentication and Firestore | Entire service-account JSON, stored as a secret environment variable |
| `TOKEN_ENCRYPTION_KEY` | Encrypting Meta access tokens at rest | 64 hexadecimal characters generated locally |
| `META_APP_ID` | Meta Embedded Signup | Meta app ID |
| `META_APP_SECRET` | Token exchange and webhook signature verification | Meta app secret |
| `META_GRAPH_API_VERSION` | Meta Graph API calls | A currently supported Graph API version |
| `META_WEBHOOK_VERIFY_TOKEN` | Webhook GET verification | A long random string chosen by the operator |

Set variables for Preview first, test, then separately configure Production when ready.

## Current capabilities

- Firebase ID-token authentication.
- Tenant-scoped agent CRUD (maximum 10 per user).
- Tenant-scoped API key creation and revocation.
- Tenant-scoped WhatsApp connection listing and disconnect.
- Meta Embedded Signup authorization-code exchange.
- Meta Cloud API text sending.
- Meta webhook signature verification and inbound message ingestion.
- QR connection request/status foundation and a pairing-code provider gate.

## Not active yet

- No real WhatsApp Web QR or pairing code is generated.
- No WhatsApp Web private protocol or session extraction is implemented.
- A live AI model is not connected; agent CRUD is not the same as an AI auto-reply engine.
- Message history is currently a basic Firestore record foundation, not a complete searchable inbox.
- Production deployment has not been requested or performed.

## Before enabling Meta messaging

1. Configure all required environment variables in Vercel.
2. Configure the Meta app's WhatsApp product and Embedded Signup settings.
3. Set the webhook callback URL to `https://YOUR_PREVIEW_HOST/api/webhook` for Preview testing, then configure the production callback only after a reviewed production release.
4. Subscribe the WhatsApp Business Account to the webhook.
5. Test with a Meta test number and a user-owned recipient number.
6. Verify Firestore ownership rules and data retention before onboarding real customers.

## Security

- Keep service-account JSON, Meta secrets, API keys, and encryption keys out of GitHub and chat.
- Use a dedicated random 32-byte key for `TOKEN_ENCRYPTION_KEY`; do not reuse Firebase or Meta credentials.
- Never return encrypted access tokens or provider session material to clients.
- Keep every connection, agent, and API key scoped to the authenticated Firebase UID.
