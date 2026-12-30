const { getAdmin, requireUser, sendJson } = require("../../lib/server");

module.exports = async function handler(req, res) {
  if (req.method !== "GET") {
    res.setHeader("Allow", "GET");
    return sendJson(res, 405, { error: "Method not allowed" });
  }
  try {
    const user = await requireUser(req);
    const snapshot = await getAdmin().firestore()
      .collection("whatsappConnections")
      .where("ownerUid", "==", user.uid)
      .limit(50)
      .get();
    return sendJson(res, 200, {
      connections: snapshot.docs.map((doc) => {
        const data = doc.data();
        return {
          id: doc.id,
          phoneNumberId: data.phoneNumberId || doc.id,
          displayPhoneNumber: data.displayPhoneNumber || null,
          verifiedName: data.verifiedName || null,
          status: data.status || "unknown",
          createdAt: data.createdAt || null
        };
      })
    });
  } catch (error) {
    return sendJson(res, error.status || 500, { error: error.status ? error.message : "Internal server error" });
  }
};
