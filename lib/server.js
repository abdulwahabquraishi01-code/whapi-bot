const admin = require("firebase-admin");
const crypto = require("crypto");

function getAdmin() {
  if (admin.apps.length) return admin;
  const raw = process.env.FIREBASE_SERVICE_ACCOUNT;
  if (!raw) throw new Error("FIREBASE_SERVICE_ACCOUNT is not configured");
  let serviceAccount;
  try { serviceAccount = JSON.parse(raw); }
  catch { serviceAccount = JSON.parse(Buffer.from(raw, "base64").toString("utf8")); }
  admin.initializeApp({ credential: admin.credential.cert(serviceAccount) });
  return admin;
}

async function requireUser(req) {
  const header = req.headers.authorization || "";
  const match = header.match(/^Bearer (.+)$/i);
  if (!match) {
    const err = new Error("Missing Firebase ID token");
    err.status = 401;
    throw err;
  }
  return getAdmin().auth().verifyIdToken(match[1]);
}

async function requireApiKey(req) {
  const rawKey = String(req.headers["x-api-key"] || "");
  if (!/^kw_live_[A-Za-z0-9_-]{30,}$/.test(rawKey)) {
    const err = new Error("A valid x-api-key header is required");
    err.status = 401;
    throw err;
  }
  const keyHash = crypto.createHash("sha256").update(rawKey).digest("hex");
  const db = getAdmin().firestore();
  const snapshot = await db.collectionGroup("apiKeys")
    .where("keyHash", "==", keyHash)
    .limit(1)
    .get();
  if (snapshot.empty) {
    const err = new Error("Invalid or revoked API key");
    err.status = 401;
    throw err;
  }
  const keyDoc = snapshot.docs[0];
  const keyData = keyDoc.data();
  if (keyData.revokedAt) {
    const err = new Error("Invalid or revoked API key");
    err.status = 401;
    throw err;
  }
  const userDoc = keyDoc.ref.parent.parent;
  if (!userDoc) {
    const err = new Error("API key owner could not be resolved");
    err.status = 401;
    throw err;
  }
  await keyDoc.ref.update({ lastUsedAt: admin.firestore.FieldValue.serverTimestamp() });
  return { uid: userDoc.id, apiKeyId: keyDoc.id };
}

async function requireApiUser(req) {
  if (req.headers["x-api-key"]) return requireApiKey(req);
  return requireUser(req);
}

function encryptToken(token) {
  const keyHex = process.env.TOKEN_ENCRYPTION_KEY || "";
  if (!/^[a-f0-9]{64}$/i.test(keyHex)) throw new Error("TOKEN_ENCRYPTION_KEY must be 32-byte hex");
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv("aes-256-gcm", Buffer.from(keyHex, "hex"), iv);
  const encrypted = Buffer.concat([cipher.update(token, "utf8"), cipher.final()]);
  return [iv.toString("hex"), cipher.getAuthTag().toString("hex"), encrypted.toString("hex")].join(".");
}

function decryptToken(payload) {
  const keyHex = process.env.TOKEN_ENCRYPTION_KEY || "";
  if (!/^[a-f0-9]{64}$/i.test(keyHex)) throw new Error("TOKEN_ENCRYPTION_KEY must be 32-byte hex");
  const [ivHex, tagHex, dataHex] = String(payload).split(".");
  if (!ivHex || !tagHex || !dataHex) throw new Error("Encrypted token payload is invalid");
  const decipher = crypto.createDecipheriv("aes-256-gcm", Buffer.from(keyHex, "hex"), Buffer.from(ivHex, "hex"));
  decipher.setAuthTag(Buffer.from(tagHex, "hex"));
  return Buffer.concat([decipher.update(Buffer.from(dataHex, "hex")), decipher.final()]).toString("utf8");
}

function sendJson(res, status, body) {
  res.status(status).setHeader("Content-Type", "application/json");
  return res.end(JSON.stringify(body));
}

module.exports = { getAdmin, requireUser, requireApiKey, requireApiUser, encryptToken, decryptToken, sendJson };
