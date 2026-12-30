const { sendJson } = require("../lib/server");

module.exports = function handler(req, res) {
  if (req.method !== "GET") return sendJson(res, 405, { error: "Method not allowed" });
  return sendJson(res, 200, {
    service: "Kinetix WhatsAgent API",
    status: "running",
    version: "0.4.0",
    capabilities: ["tenant-scoped-agent-management", "tenant-api-key-management", "tenant-connection-management", "whatsapp-webhook-ingestion", "whatsapp-cloud-api-send"],
    endpoints: [
      "GET /api/health",
      "GET|POST /api/agents",
      "GET|PATCH|DELETE /api/agents/:agentId",
      "GET|POST /api/keys",
      "DELETE /api/keys/:keyId",
      "GET /api/connections",
      "POST /api/connections/exchange",
      "DELETE /api/connections/:connectionId",
      "GET|POST /api/webhook",
      "POST /api/messages/send"
    ]
  });
};
