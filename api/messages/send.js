const { getAdmin, requireApiUser, decryptToken, sendJson } = require("../../lib/server");

module.exports = async function handler(req, res) {
  if (req.method !== "POST") {
    res.setHeader("Allow", "POST");
    return sendJson(res, 405, { error: "Method not allowed" });
  }
  try {
    const user = await requireApiUser(req);
    const { phoneNumberId, to, text } = req.body || {};
    if (!phoneNumberId || !/^\+?[1-9]\d{7,14}$/.test(String(to || "")) || typeof text !== "string" || !text.trim() || text.length > 4000) {
      return sendJson(res, 400, { error: "Provide phoneNumberId, a valid recipient number, and text (max 4000 characters)" });
    }
    const db = getAdmin().firestore();
    const ref = db.collection("whatsappConnections").doc(String(phoneNumberId));
    const snap = await ref.get();
    if (!snap.exists || snap.data().ownerUid !== user.uid || snap.data().status !== "active") {
      return sendJson(res, 403, { error: "WhatsApp number is not connected to this account" });
    }
    const connection = snap.data();
    const accessToken = decryptToken(connection.encryptedAccessToken);
    const version = process.env.META_GRAPH_API_VERSION;
    if (!version) return sendJson(res, 503, { error: "META_GRAPH_API_VERSION is not configured" });
    const response = await fetch(`https://graph.facebook.com/${version}/${encodeURIComponent(phoneNumberId)}/messages`, {
      method: "POST",
      headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
      body: JSON.stringify({
        messaging_product: "whatsapp",
        recipient_type: "individual",
        to: String(to).replace(/^\+/, ""),
        type: "text",
        text: { preview_url: false, body: text.trim() }
      })
    });
    const result = await response.json();
    if (!response.ok) return sendJson(res, response.status, { error: "Meta API rejected the message", details: result });
    await db.collection("whatsappMessages").add({
      ownerUid: user.uid,
      phoneNumberId: String(phoneNumberId),
      to: String(to),
      direction: "outbound",
      providerMessageId: result.messages?.[0]?.id || null,
      createdAt: getAdmin().firestore.FieldValue.serverTimestamp()
    });
    return sendJson(res, 200, { ok: true, messageId: result.messages?.[0]?.id || null });
  } catch (error) {
    return sendJson(res, error.status || 500, { error: error.status ? error.message : "Internal server error" });
  }
};
