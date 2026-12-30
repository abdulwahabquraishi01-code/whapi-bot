const { sendJson } = require("../lib/server");

module.exports = function handler(req, res) {
  if (req.method !== "GET") return sendJson(res, 405, { error: "Method not allowed" });
  return sendJson(res, 200, {
    service: "Kinetix WhatsAgent API",
    status: "running",
    endpoints: ["/api/health", "/api/webhook", "/api/messages/send"]
  });
};
