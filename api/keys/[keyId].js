const { getAdmin, requireUser, sendJson } = require("../../lib/server");

module.exports = async function handler(req, res) {
  if (req.method !== "DELETE") {
    res.setHeader("Allow", "DELETE");
    return sendJson(res, 405, { error: "Method not allowed" });
  }
  try {
    const user = await requireUser(req);
    const keyId = String(req.query.keyId || "");
    if (!/^[A-Za-z0-9_-]{10,128}$/.test(keyId)) return sendJson(res, 400, { error: "Invalid keyId" });

    const ref = getAdmin().firestore()
      .collection("users").doc(user.uid)
      .collection("apiKeys").doc(keyId);
    const snapshot = await ref.get();
    if (!snapshot.exists) return sendJson(res, 404, { error: "API key not found" });
    await ref.update({ revokedAt: getAdmin().firestore.FieldValue.serverTimestamp() });
    return sendJson(res, 200, { ok: true, revoked: true, keyId });
  } catch (error) {
    return sendJson(res, error.status || 500, { error: error.status ? error.message : "Internal server error" });
  }
};
