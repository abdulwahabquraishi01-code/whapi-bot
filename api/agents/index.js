const { getAdmin, requireUser, sendJson } = require("../../lib/server");

const MAX_AGENTS_PER_USER = 10;

function cleanText(value, max) {
  return typeof value === "string" ? value.trim().slice(0, max) : "";
}

module.exports = async function handler(req, res) {
  try {
    const user = await requireUser(req);
    const db = getAdmin().firestore();
    const agents = db.collection("users").doc(user.uid).collection("agents");

    if (req.method === "GET") {
      const snapshot = await agents.orderBy("updatedAt", "desc").limit(50).get();
      return sendJson(res, 200, {
        agents: snapshot.docs.map((doc) => ({ id: doc.id, ...doc.data() }))
      });
    }

    if (req.method === "POST") {
      const body = req.body || {};
      const name = cleanText(body.name, 80);
      const instructions = cleanText(body.instructions, 8000);
      const language = cleanText(body.language || "auto", 24);
      if (!name || !instructions) {
        return sendJson(res, 400, { error: "name and instructions are required" });
      }
      const existing = await agents.limit(MAX_AGENTS_PER_USER).get();
      if (existing.size >= MAX_AGENTS_PER_USER) {
        return sendJson(res, 409, { error: "Agent limit reached", limit: MAX_AGENTS_PER_USER });
      }
      const now = getAdmin().firestore.FieldValue.serverTimestamp();
      const doc = await agents.add({
        name,
        instructions,
        language,
        enabled: false,
        replyMode: "draft",
        createdAt: now,
        updatedAt: now
      });
      return sendJson(res, 201, {
        ok: true,
        agent: { id: doc.id, name, instructions, language, enabled: false, replyMode: "draft" }
      });
    }

    res.setHeader("Allow", "GET, POST");
    return sendJson(res, 405, { error: "Method not allowed" });
  } catch (error) {
    return sendJson(res, error.status || 500, {
      error: error.status ? error.message : "Internal server error"
    });
  }
};
