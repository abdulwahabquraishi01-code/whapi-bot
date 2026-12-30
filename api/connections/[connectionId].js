const { getAdmin, requireUser, sendJson } = require("../../lib/server");

module.exports = async function handler(req, res) {
  if (req.method !== "DELETE") {
    res.setHeader("Allow", "DELETE");
    return sendJson(res, 405, { error: "Method not allowed" });
  }
  try {
    const user = await requireUser(req);
    const connectionId = String(req.query.connectionId || "");
    if (!/^[A-Za-z0-9_-]{5,128}$/.test(connectionId)) {
      return sendJson(res, 400, { error: "Invalid connectionId" });
    }
    const ref = getAdmin().firestore().collection("whatsappConnections").doc(connectionId);
    const snapshot = await ref.get();
    if (!snapshot.exists || snapshot.data().ownerUid !== user.uid) {
      return sendJson(res, 404, { error: "Connection not found" });
    }
    await ref.update({
      status: "disconnected",
      disconnectedAt: getAdmin().firestore.FieldValue.serverTimestamp(),
      encryptedAccessToken: getAdmin().firestore.FieldValue.delete()
    });
    return sendJson(res, 200, { ok: true, disconnected: true, connectionId });
  } catch (error) {
    return sendJson(res, error.status || 500, { error: error.status ? error.message : "Internal server error" });
  }
};
