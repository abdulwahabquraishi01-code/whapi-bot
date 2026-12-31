# WhatsApp connection transport

## Current implementation

The `whatsagent-api` Edge Function now supports organization-scoped connection records:

- `GET /v1/connections` lists the signed-in user's organization channels.
- `POST /v1/connections` creates a pending channel record. JSON body: `{"label":"Support line"}`.
- `DELETE /v1/connections/{connection_id}` marks an owned channel as disconnected.

A pending record is **not** a linked WhatsApp device. The QR endpoint intentionally returns HTTP 501 until a supported, authorized WhatsApp transport is configured. This code does not generate QR codes, pairing codes, browser sessions, or WhatsApp Web credentials.

## Transport integration requirements

Before enabling device linking, select a provider with documented authorization and integration terms. The adapter must:

1. Start an account-owner-authorized linking flow.
2. Return only provider-issued, short-lived linking material to the same authenticated organization.
3. Store provider credentials only in server-side secret storage; never return them to the browser or write them to Git.
4. Verify provider callbacks/webhooks and bind every event to the correct organization and connection.
5. Support disconnect/revocation and remove or invalidate credentials on disconnect.

Do not implement session scraping, reverse-engineered WhatsApp Web protocols, QR interception, or reuse of another person's session.
