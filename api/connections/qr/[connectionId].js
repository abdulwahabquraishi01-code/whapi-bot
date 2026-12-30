const { getAdmin, requireUser, sendJson } = require("../../../lib/server");

module.exports = async function handler(req, res) {
  if (req.method !== "GET") {
    res.setHeader("Allow", "GET");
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

    const data = snapshot.data();
    return sendJson(res, 200, {
      connection: {
        id: snapshot.id,
        status: data.status || "unknown",
        connectionMethod: data.connectionMethod || null,
        qrAvailable: false,
        pairingCodeAvailable: false,
        createdAt: data.createdAt || null,
        updatedAt: data.updatedAt || null
      },
      message: "Live QR and pairing are unavailable until a verified provider is configured."
    });
  } catch (error) {
    return sendJson(res, error.status || 500, {
      error: error.status ? error.message : "Internal server error"
    });
  }
};
