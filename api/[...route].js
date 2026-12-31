const { sendJson } = require("../lib/server");

const routes = [
  { method: "GET", pattern: /^\/api\/health\/?$/, load: () => require("../lib/routes/health") },
  { method: ["GET", "POST"], pattern: /^\/api\/webhook\/?$/, load: () => require("../lib/routes/webhook") },
  { method: "POST", pattern: /^\/api\/messages\/send\/?$/, load: () => require("../lib/routes/messages/send") },
  { method: ["GET", "POST"], pattern: /^\/api\/agents\/?$/, load: () => require("../lib/routes/agents/index") },
  { method: ["GET", "PATCH", "DELETE"], pattern: /^\/api\/agents\/([A-Za-z0-9_-]{10,128})\/?$/, param: "agentId", load: () => require("../lib/routes/agents/[agentId]") },
  { method: ["GET", "POST"], pattern: /^\/api\/keys\/?$/, load: () => require("../lib/routes/keys/index") },
  { method: "DELETE", pattern: /^\/api\/keys\/([A-Za-z0-9_-]{10,128})\/?$/, param: "keyId", load: () => require("../lib/routes/keys/[keyId]") },
  { method: "GET", pattern: /^\/api\/connections\/?$/, load: () => require("../lib/routes/connections/index") },
  { method: "POST", pattern: /^\/api\/connections\/exchange\/?$/, load: () => require("../lib/routes/connections/exchange") },
  { method: "POST", pattern: /^\/api\/connections\/qr\/devices\/?$/, load: () => require("../lib/routes/connections/qr/devices") },
  { method: "POST", pattern: /^\/api\/connections\/qr\/([A-Za-z0-9_-]{5,128})\/pairing-code\/?$/, param: "connectionId", load: () => require("../lib/routes/connections/qr/[connectionId]/pairing-code") },
  { method: "GET", pattern: /^\/api\/connections\/qr\/([A-Za-z0-9_-]{5,128})\/?$/, param: "connectionId", load: () => require("../lib/routes/connections/qr/[connectionId]") },
  { method: "DELETE", pattern: /^\/api\/connections\/([A-Za-z0-9_-]{5,128})\/?$/, param: "connectionId", load: () => require("../lib/routes/connections/[connectionId]") }
];

async function readBody(req) {
  const chunks = [];
  for await (const chunk of req) chunks.push(Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk));
  return Buffer.concat(chunks);
}

module.exports = async function handler(req, res) {
  try {
    const url = new URL(req.url || "/", "http://localhost");
    const pathname = url.pathname;
    const route = routes.map((item) => ({ item, match: pathname.match(item.pattern) }))
      .find(({ item, match }) => match && (Array.isArray(item.method) ? item.method.includes(req.method) : item.method === req.method));

    if (!route) {
      const knownPath = routes.some((item) => item.pattern.test(pathname));
      if (knownPath) {
        res.setHeader("Allow", routes.filter((item) => item.pattern.test(pathname))
          .flatMap((item) => Array.isArray(item.method) ? item.method : [item.method]).join(", "));
        return sendJson(res, 405, { error: "Method not allowed" });
      }
      return sendJson(res, 404, { error: "API route not found" });
    }

    req.query = Object.fromEntries(url.searchParams.entries());
    if (route.item.param) req.query[route.item.param] = route.match[1];

    if (req.method !== "GET" && req.method !== "HEAD") {
      const raw = await readBody(req);
      if (pathname === "/api/webhook") {
        req.body = raw;
      } else if (raw.length) {
        try { req.body = JSON.parse(raw.toString("utf8")); }
        catch { return sendJson(res, 400, { error: "Request body must be valid JSON" }); }
      } else {
        req.body = {};
      }
    }

    return route.item.load()(req, res);
  } catch (error) {
    return sendJson(res, 500, { error: "Internal server error" });
  }
};

module.exports.config = { api: { bodyParser: false } };
