const { getAdmin, requireUser, sendJson } = require("../../../lib/server");

module.exports = async function handler(req, res) {
  if (req.method !== "POST") {
    res.setHeader("Allow", "POST");
    return sendJson(res, 405, { error: "Method not allowed" });
  }

  try {
    const user = await requireUser(req);
    const db = getAdmin().firestore();
    const active = await db.collection("whatsappConnections")
      .where("ownerUid", "==", user.uid)
      .where("status", "in", ["pending_provider", "connecting", "connected"])
      .limit(5)
      .get();

    if (active.size >= 5) {
      return sendJson(res, 409, { error: "Connection limit reached", limit: 5 });
    }

    const now = getAdmin().firestore.FieldValue.serverTimestamp();
    const ref = db.collection("whatsappConnections").doc();
    await ref.create({
      ownerUid: user.uid,
      provider: null,
      providerDeviceId: null,
      status: "provider_required",
      connectionMethod: "qr_or_pairing",
      qrAvailable: false,
      pairingCodeAvailable: false,
      createdAt: now,
      updatedAt: now
    });

    return sendJson(res, 202, {
      ok: true,
      connection: {
        id: ref.id,
        status: "provider_required",
        qrAvailable: false,
        pairingCodeAvailable: false
      },
      message: "A verified WhatsApp connection provider must be configured before QR or pairing can be issued."
    });
  } catch (error) {
    return sendJson(res, error.status || 500, {
      error: error.status ? error.message : "Internal server error"
    });
  }
};
