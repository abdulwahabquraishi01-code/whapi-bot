# QR + Pairing Code provider integration

## Status

This integration is a design scaffold only. No WhatsApp Web session is created, no QR is fabricated, and no provider request is made until a provider's authorization and supported API contract have been reviewed.

## Required provider contract

A provider must supply current documentation and written confirmation that its service is authorized for the intended commercial use and complies with the applicable WhatsApp terms. The contract must document:

- Tenant/device creation with an idempotency key.
- QR retrieval and expiry semantics.
- Pairing-code creation for a number owned by the authenticated end user.
- Connection status and disconnect operations.
- Webhook signature verification, event replay protection, and tenant/device identifiers.
- Data retention, encryption, deletion, and incident-response terms.
- Rate limits, pricing, and support contact.

Do not accept a provider that asks customers to share an existing WhatsApp session, export session files, or provide one-time login codes to an operator.

## Intended API shape (not active)

All endpoints must require Firebase user authentication and bind every provider device to the authenticated Firebase UID.

- `POST /api/connections/qr/devices` — create a pending device for the signed-in user.
- `GET /api/connections/qr/:connectionId` — retrieve the provider-generated QR only for its owner; never persist raw QR/session secrets.
- `POST /api/connections/qr/:connectionId/pairing-code` — request a provider-generated pairing code for the user's own number.
- `GET /api/connections/qr/:connectionId/status` — return a sanitized connection state.
- `DELETE /api/connections/qr/:connectionId` — disconnect and revoke the provider session.

## Security requirements

1. Provider credentials stay in Vercel environment variables; never put them in client code, Git, logs, or chat.
2. Encrypt any provider session credential at rest with a dedicated key and never return it to the client.
3. Enforce owner checks on every read, write, status, and disconnect operation.
4. Use short-lived QR/pairing data; redact it from logs and error reports.
5. Verify provider webhooks cryptographically and reject replayed events.
6. Apply per-user rate limits and explicit user confirmation before starting a link.
7. Do not implement reverse-engineered WhatsApp Web protocols or session extraction.

## Activation gate

The QR and pairing endpoints must remain unavailable until the provider contract above is reviewed and its supported API, authentication scheme, webhook format, and terms are confirmed. At that point, implement a provider adapter against the verified documentation and add integration tests.
