const crypto = require("crypto");
const { getAdmin, requireUser, sendJson } = require("../../lib/server");

const MAX_KEYS = 10;

module.exports = async function handler(req, res) {
  try {
    const user = await requireUser(req);
    const db = getAdmin().firestore();
    const keys = db.collection("users").doc(user.uid).collection("apiKeys");

    if (req.method === "GET") {
      const snapshot = await keys.orderBy("createdAt", "desc").limit(MAX_KEYS).get();
      return sendJson(res, 200, {
        keys: snapshot.docs.map((doc) => {
          const data = doc.data();
          return {
            id: doc.id,
            name: data.name,
            prefix: data.prefix,
            status: data.revokedAt ? "revoked" : "active",
            createdAt: data.createdAt || null,
            lastUsedAt: data.lastUsedAt || null
          };
        })
      });
    }

    if (req.method === "POST") {
      const name = typeof req.body?.name === "string" ? req.body.name.trim().slice(0, 60) : "";
      if (!name) return sendJson(res, 400, { error: "A key name is required" });
      const active = await keys.where("revokedAt", "==", null).limit(MAX_KEYS).get();
      if (active.size >= MAX_KEYS) return sendJson(res, 409, { error: "API key limit reached", limit: MAX_KEYS });

      const secret = "kw_live_" + crypto.randomBytes(32).toString("base64url");
      const hash = crypto.createHash("sha256").update(secret).digest("hex");
      const now = getAdmin().firestore.FieldValue.serverTimestamp();
      const doc = await keys.add({
        name,
        prefix: secret.slice(0, 15),
        keyHash: hash,
        createdAt: now,
        revokedAt: null,
        lastUsedAt: null
      });
      return sendJson(res, 201, {
        ok: true,
        id: doc.id,
        name,
        apiKey: secret,
        warning: "Copy this key now. It cannot be displayed again."
      });
    }

    res.setHeader("Allow", "GET, POST");
    return sendJson(res, 405, { error: "Method not allowed" });
  } catch (error) {
    return sendJson(res, error.status || 500, { error: error.status ? error.message : "Internal server error" });
  }
};
