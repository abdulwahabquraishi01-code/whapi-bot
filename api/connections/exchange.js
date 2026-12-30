const { getAdmin, requireUser, encryptToken, sendJson } = require("../../lib/server");

function validId(value) {
  return /^[0-9]{5,32}$/.test(String(value || ""));
}

module.exports = async function handler(req, res) {
  if (req.method !== "POST") {
    res.setHeader("Allow", "POST");
    return sendJson(res, 405, { error: "Method not allowed" });
  }

  try {
    const user = await requireUser(req);
    const { code, wabaId, phoneNumberId } = req.body || {};
    if (typeof code !== "string" || code.length < 10 || code.length > 4096 ||
        !validId(wabaId) || !validId(phoneNumberId)) {
      return sendJson(res, 400, { error: "Provide the Embedded Signup authorization code, wabaId, and phoneNumberId" });
    }

    const appId = process.env.META_APP_ID;
    const appSecret = process.env.META_APP_SECRET;
    const version = process.env.META_GRAPH_API_VERSION;
    if (!appId || !appSecret || !version) {
      return sendJson(res, 503, { error: "Meta onboarding is not configured. Set META_APP_ID, META_APP_SECRET, and META_GRAPH_API_VERSION." });
    }

    const tokenUrl = new URL(`https://graph.facebook.com/${version}/oauth/access_token`);
    tokenUrl.search = new URLSearchParams({
      client_id: appId,
      client_secret: appSecret,
      code
    }).toString();

    const tokenResponse = await fetch(tokenUrl, { method: "GET" });
    const tokenResult = await tokenResponse.json();
    if (!tokenResponse.ok || !tokenResult.access_token) {
      return sendJson(res, 400, { error: "Meta authorization-code exchange failed", metaCode: tokenResult.error?.code || null });
    }

    const accessToken = tokenResult.access_token;
    const phoneUrl = new URL(`https://graph.facebook.com/${version}/${wabaId}/phone_numbers`);
    phoneUrl.searchParams.set("fields", "id,display_phone_number,verified_name");
    const phoneResponse = await fetch(phoneUrl, {
      headers: { Authorization: `Bearer ${accessToken}` }
    });
    const phoneResult = await phoneResponse.json();
    if (!phoneResponse.ok || !Array.isArray(phoneResult.data)) {
      return sendJson(res, 403, { error: "Could not verify access to the selected WhatsApp Business Account" });
    }

    const phone = phoneResult.data.find((item) => String(item.id) === String(phoneNumberId));
    if (!phone) {
      return sendJson(res, 403, { error: "The selected phone number is not part of the authorized WhatsApp Business Account" });
    }

    const subscribeUrl = `https://graph.facebook.com/${version}/${wabaId}/subscribed_apps`;
    const subscribeResponse = await fetch(subscribeUrl, {
      method: "POST",
      headers: { Authorization: `Bearer ${accessToken}` }
    });
    const subscribeResult = await subscribeResponse.json();
    if (!subscribeResponse.ok) {
      return sendJson(res, 502, { error: "WhatsApp account was verified but webhook subscription failed", metaCode: subscribeResult.error?.code || null });
    }

    const db = getAdmin().firestore();
    const ref = db.collection("whatsappConnections").doc(String(phoneNumberId));
    const existing = await ref.get();
    if (existing.exists && existing.data().ownerUid !== user.uid) {
      return sendJson(res, 409, { error: "This WhatsApp phone number is already connected to another account" });
    }

    await ref.set({
      ownerUid: user.uid,
      wabaId: String(wabaId),
      phoneNumberId: String(phoneNumberId),
      displayPhoneNumber: phone.display_phone_number || null,
      verifiedName: phone.verified_name || null,
      encryptedAccessToken: encryptToken(accessToken),
      status: "active",
      transport: "meta-cloud-api",
      connectedAt: getAdmin().firestore.FieldValue.serverTimestamp(),
      updatedAt: getAdmin().firestore.FieldValue.serverTimestamp()
    }, { merge: true });

    return sendJson(res, 201, {
      ok: true,
      connection: {
        id: String(phoneNumberId),
        wabaId: String(wabaId),
        phoneNumberId: String(phoneNumberId),
        displayPhoneNumber: phone.display_phone_number || null,
        verifiedName: phone.verified_name || null,
        status: "active"
      }
    });
  } catch (error) {
    return sendJson(res, error.status || 500, {
      error: error.status ? error.message : "Internal server error"
    });
  }
};
