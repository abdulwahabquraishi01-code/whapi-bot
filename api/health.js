const { sendJson } = require("../lib/server");

module.exports = function handler(req, res) {
  if (req.method !== "GET") return sendJson(res, 405, { error: "Method not allowed" });
  return sendJson(res, 200, { ok: true, service: "Kinetix WhatsAgent API", version: "0.1.0", whatsappTransport: "Meta WhatsApp Cloud API" });
};
