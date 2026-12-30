const { getAdmin, requireUser, sendJson } = require("../../lib/server");

function cleanText(value, max) {
  return typeof value === "string" ? value.trim().slice(0, max) : "";
}

module.exports = async function handler(req, res) {
  try {
    const user = await requireUser(req);
    const agentId = String(req.query.agentId || "");
    if (!/^[A-Za-z0-9_-]{10,128}$/.test(agentId)) {
      return sendJson(res, 400, { error: "Invalid agentId" });
    }

    const db = getAdmin().firestore();
    const ref = db.collection("users").doc(user.uid).collection("agents").doc(agentId);
    const snapshot = await ref.get();
    if (!snapshot.exists) return sendJson(res, 404, { error: "Agent not found" });

    if (req.method === "GET") {
      return sendJson(res, 200, { agent: { id: snapshot.id, ...snapshot.data() } });
    }

    if (req.method === "PATCH") {
      const body = req.body || {};
      const updates = {};
      if (body.name !== undefined) {
        const name = cleanText(body.name, 80);
        if (!name) return sendJson(res, 400, { error: "name cannot be empty" });
        updates.name = name;
      }
      if (body.instructions !== undefined) {
        const instructions = cleanText(body.instructions, 8000);
        if (!instructions) return sendJson(res, 400, { error: "instructions cannot be empty" });
        updates.instructions = instructions;
      }
      if (body.language !== undefined) {
        const language = cleanText(body.language, 24);
        if (!language) return sendJson(res, 400, { error: "language cannot be empty" });
        updates.language = language;
      }
      if (body.enabled !== undefined) {
        if (typeof body.enabled !== "boolean") return sendJson(res, 400, { error: "enabled must be boolean" });
        updates.enabled = body.enabled;
      }
      if (body.replyMode !== undefined) {
        if (!["draft", "auto"].includes(body.replyMode)) {
          return sendJson(res, 400, { error: "replyMode must be draft or auto" });
        }
        updates.replyMode = body.replyMode;
      }
      if (!Object.keys(updates).length) return sendJson(res, 400, { error: "No supported fields supplied" });
      updates.updatedAt = getAdmin().firestore.FieldValue.serverTimestamp();
      await ref.update(updates);
      return sendJson(res, 200, { ok: true, agentId, updated: Object.keys(updates).filter((key) => key !== "updatedAt") });
    }

    if (req.method === "DELETE") {
      await ref.delete();
      return sendJson(res, 200, { ok: true, deleted: true, agentId });
    }

    res.setHeader("Allow", "GET, PATCH, DELETE");
    return sendJson(res, 405, { error: "Method not allowed" });
  } catch (error) {
    return sendJson(res, error.status || 500, {
      error: error.status ? error.message : "Internal server error"
    });
  }
};
