const { getAdmin, requireUser, sendJson } = require("../../../../lib/server");

module.exports = async function handler(req, res) {
  if (req.method !== "POST") {
    res.setHeader("Allow", "POST");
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

    return sendJson(res, 503, {
      error: "PAIRING_PROVIDER_NOT_CONFIGURED",
      pairingCodeAvailable: false,
      message: "No pairing code was generated. Configure a verified provider that explicitly supports user-authorized device linking."
    });
  } catch (error) {
    return sendJson(res, error.status || 500, {
      error: error.status ? error.message : "Internal server error"
    });
  }
};
