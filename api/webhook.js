const crypto = require("crypto");
const { getAdmin, sendJson } = require("../lib/server");

module.exports = async function handler(req, res) {
  const verifyToken = process.env.META_WEBHOOK_VERIFY_TOKEN;
  if (req.method === "GET") {
    const mode = req.query["hub.mode"];
    const token = req.query["hub.verify_token"];
    const challenge = req.query["hub.challenge"];
    if (mode === "subscribe" && verifyToken && token === verifyToken) return res.status(200).send(String(challenge || ""));
    return res.status(403).send("Verification failed");
  }
  if (req.method !== "POST") return sendJson(res, 405, { error: "Method not allowed" });
  try {
    const secret = process.env.META_APP_SECRET;
    if (!secret) return sendJson(res, 503, { error: "Webhook signature secret is not configured" });
    const raw = Buffer.isBuffer(req.body) ? req.body : Buffer.from(typeof req.body === "string" ? req.body : JSON.stringify(req.body || {}));
    const signature = req.headers["x-hub-signature-256"] || "";
    const expected = "sha256=" + crypto.createHmac("sha256", secret).update(raw).digest("hex");
    const a = Buffer.from(signature);
    const b = Buffer.from(expected);
    if (a.length !== b.length || !crypto.timingSafeEqual(a, b)) return sendJson(res, 401, { error: "Invalid webhook signature" });

    const payload = JSON.parse(raw.toString("utf8"));
    const db = getAdmin().firestore();
    const writes = [];
    for (const entry of payload.entry || []) {
      for (const change of entry.changes || []) {
        const value = change.value || {};
        const phoneNumberId = value.metadata?.phone_number_id;
        for (const message of value.messages || []) {
          writes.push(db.collection("whatsappInbound").add({
            phoneNumberId: phoneNumberId || null,
            from: message.from || null,
            messageId: message.id || null,
            type: message.type || "unknown",
            text: message.text?.body || null,
            timestamp: message.timestamp || null,
            status: "received",
            receivedAt: getAdmin().firestore.FieldValue.serverTimestamp()
          }));
        }
      }
    }
    await Promise.all(writes);
    return sendJson(res, 200, { ok: true, received: writes.length });
  } catch (error) {
    return sendJson(res, 500, { error: "Webhook processing failed" });
  }
};

module.exports.config = { api: { bodyParser: false } };
