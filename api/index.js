const { sendJson } = require("../lib/server");

module.exports = function handler(req, res) {
  if (req.method !== "GET") return sendJson(res, 405, { error: "Method not allowed" });
  return sendJson(res, 200, {
    service: "Kinetix WhatsAgent API",
    status: "running",
    version: "0.5.0",
    capabilities: [
      "tenant-scoped-agent-management",
      "tenant-api-key-management",
      "tenant-connection-management",
      "qr-connection-request-foundation",
      "owner-scoped-connection-status",
      "provider-gated-pairing-code",
      "whatsapp-webhook-ingestion",
      "whatsapp-cloud-api-send"
    ],
    endpoints: [
      "GET /api/health",
      "GET|POST /api/agents",
      "GET|PATCH|DELETE /api/agents/:agentId",
      "GET|POST /api/keys",
      "DELETE /api/keys/:keyId",
      "GET /api/connections",
      "POST /api/connections/qr/devices",
      "GET /api/connections/qr/:connectionId",
      "POST /api/connections/qr/:connectionId/pairing-code",
      "POST /api/connections/exchange",
      "DELETE /api/connections/:connectionId",
      "GET|POST /api/webhook",
      "POST /api/messages/send"
    ],
    qrPairing: {
      foundation: "implemented",
      liveProvider: "not-configured",
      realQrAvailable: false,
      realPairingCodeAvailable: false
    }
  });
};
