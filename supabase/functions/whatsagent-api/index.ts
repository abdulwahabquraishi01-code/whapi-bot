import { createClient } from "npm:@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-api-key",
  "Access-Control-Allow-Methods": "GET, POST, PATCH, DELETE, OPTIONS",
  "Content-Type": "application/json",
};

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: cors });
}

function getAdmin() {
  const url = Deno.env.get("SUPABASE_URL");
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !serviceKey) throw new Error("Server credentials are not configured");
  return createClient(url, serviceKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });
}

async function getUser(req: Request) {
  const auth = req.headers.get("authorization") || "";
  const token = auth.match(/^Bearer\s+(.+)$/i)?.[1];
  if (!token) return null;
  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  if (!url || !anon) throw new Error("Authentication service is not configured");
  const client = createClient(url, anon, {
    auth: { persistSession: false, autoRefreshToken: false },
    global: { headers: { Authorization: `Bearer ${token}` } },
  });
  const { data, error } = await client.auth.getUser(token);
  if (error || !data.user) return null;
  return { user: data.user, client };
}

async function getOrCreateOrg(client: any, userId: string) {
  const { data, error } = await client.from("organizations")
    .select("id").eq("owner_id", userId).limit(1).maybeSingle();
  if (error) throw error;
  if (data?.id) return data.id;
  const { data: created, error: createError } = await client.from("organizations")
    .insert({ name: "Kinetix WhatsAgent", owner_id: userId })
    .select("id").single();
  if (createError) throw createError;
  return created.id;
}

function makeApiKey() {
  const bytes = new Uint8Array(32);
  crypto.getRandomValues(bytes);
  const encoded = btoa(String.fromCharCode(...bytes))
    .replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
  return "kw_live_" + encoded;
}

async function hashKey(value: string) {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return Array.from(new Uint8Array(digest)).map((b) => b.toString(16).padStart(2, "0")).join("");
}

async function resolveAccess(req: Request) {
  const userSession = await getUser(req);
  if (userSession) {
    const orgId = await getOrCreateOrg(userSession.client, userSession.user.id);
    return { orgId, client: userSession.client, authType: "supabase_user" as const };
  }

  const suppliedKey = req.headers.get("x-api-key");
  if (!suppliedKey || !suppliedKey.startsWith("kw_live_")) return null;
  const admin = getAdmin();
  const keyHash = await hashKey(suppliedKey);
  const { data, error } = await admin.from("api_keys")
    .select("id,organization_id")
    .eq("key_hash", keyHash)
    .is("revoked_at", null)
    .or("expires_at.is.null,expires_at.gt." + new Date().toISOString())
    .maybeSingle();
  if (error) throw error;
  if (!data) return null;
  await admin.from("api_keys").update({ last_used_at: new Date().toISOString() }).eq("id", data.id);
  return { orgId: data.organization_id, client: admin, authType: "api_key" as const };
}

function validSettings(value: unknown) {
  return value !== null && typeof value === "object" && !Array.isArray(value);
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  const url = new URL(req.url);
  const path = url.pathname.replace(/^\/functions\/v1\/whatsagent-api/, "") || "/";

  if (req.method === "GET" && (path === "/" || path === "/health")) {
    return json(200, {
      ok: true,
      service: "Kinetix WhatsAgent API",
      version: "0.3.0",
      runtime: "supabase-edge-functions",
      database: "connected",
      agentCrud: true,
      apiKeyManagement: true,
      whatsappTransport: "not-configured",
      realQrAvailable: false,
      realPairingCodeAvailable: false
    });
  }

  let access;
  try {
    access = await resolveAccess(req);
  } catch (error) {
    console.error("Authentication error:", error);
    return json(503, { error: "Authentication service unavailable" });
  }
  if (!access) return json(401, { error: "Valid Supabase session or Kinetix API key required" });

  try {
    // API key management is restricted to a signed-in Supabase user.
    if (path === "/v1/api-keys" && access.authType !== "supabase_user") {
      return json(403, { error: "Sign in to manage API keys" });
    }

    if (path === "/v1/api-keys" && req.method === "GET") {
      const { data, error } = await access.client.from("api_keys")
        .select("id,name,key_prefix,last_used_at,expires_at,revoked_at,created_at")
        .eq("organization_id", access.orgId)
        .order("created_at", { ascending: false }).limit(100);
      if (error) throw error;
      return json(200, { apiKeys: data || [] });
    }

    if (path === "/v1/api-keys" && req.method === "POST") {
      const body = await req.json().catch(() => ({}));
      const name = typeof body.name === "string" ? body.name.trim().slice(0, 80) : "";
      if (!name) return json(400, { error: "API key name is required" });
      let expiresAt: string | null = null;
      if (body.expiresAt !== undefined && body.expiresAt !== null && body.expiresAt !== "") {
        const parsed = new Date(body.expiresAt);
        if (!Number.isFinite(parsed.getTime()) || parsed.getTime() <= Date.now()) {
          return json(400, { error: "expiresAt must be a future date" });
        }
        expiresAt = parsed.toISOString();
      }
      const { count, error: countError } = await access.client.from("api_keys")
        .select("id", { count: "exact", head: true })
        .eq("organization_id", access.orgId).is("revoked_at", null);
      if (countError) throw countError;
      if ((count || 0) >= 20) return json(409, { error: "Active API key limit reached", limit: 20 });
      const rawKey = makeApiKey();
      const keyHash = await hashKey(rawKey);
      const { data, error } = await access.client.from("api_keys").insert({
        organization_id: access.orgId,
        name,
        key_prefix: rawKey.slice(0, 16),
        key_hash: keyHash,
        expires_at: expiresAt,
      }).select("id,name,key_prefix,expires_at,created_at").single();
      if (error) throw error;
      return json(201, { ok: true, apiKey: data, secret: rawKey, warning: "Copy this key now. It will not be shown again." });
    }

    const keyMatch = path.match(/^\/v1\/api-keys\/([0-9a-f-]{36})$/i);
    if (keyMatch && req.method === "DELETE") {
      if (access.authType !== "supabase_user") return json(403, { error: "Sign in to revoke API keys" });
      const { data, error } = await access.client.from("api_keys")
        .update({ revoked_at: new Date().toISOString() })
        .eq("id", keyMatch[1]).eq("organization_id", access.orgId)
        .is("revoked_at", null).select("id").maybeSingle();
      if (error) throw error;
      if (!data) return json(404, { error: "API key not found or already revoked" });
      return json(200, { ok: true, revoked: true, id: data.id });
    }

    if (path === "/v1/agents" && req.method === "GET") {
      const { data, error } = await access.client.from("agents")
        .select("id,name,instructions,status,settings,created_at,updated_at")
        .eq("organization_id", access.orgId).order("created_at", { ascending: false }).limit(100);
      if (error) throw error;
      return json(200, { agents: data || [] });
    }

    if (path === "/v1/agents" && req.method === "POST") {
      const body = await req.json().catch(() => ({}));
      const name = typeof body.name === "string" ? body.name.trim().slice(0, 120) : "";
      const instructions = typeof body.instructions === "string" ? body.instructions.trim().slice(0, 8000) : "";
      if (!name) return json(400, { error: "name is required" });
      if (body.settings !== undefined && !validSettings(body.settings)) return json(400, { error: "settings must be a JSON object" });
      const { count, error: countError } = await access.client.from("agents")
        .select("id", { count: "exact", head: true }).eq("organization_id", access.orgId);
      if (countError) throw countError;
      if ((count || 0) >= 50) return json(409, { error: "Agent limit reached", limit: 50 });
      const { data, error } = await access.client.from("agents").insert({
        organization_id: access.orgId, name, instructions,
        status: "draft", settings: body.settings || {},
      }).select("id,name,instructions,status,settings,created_at,updated_at").single();
      if (error) throw error;
      return json(201, { ok: true, agent: data });
    }

    const agentMatch = path.match(/^\/v1\/agents\/([0-9a-f-]{36})$/i);
    if (agentMatch && req.method === "PATCH") {
      const body = await req.json().catch(() => ({}));
      const patch: Record<string, unknown> = {};
      if (typeof body.name === "string") {
        const name = body.name.trim().slice(0, 120);
        if (!name) return json(400, { error: "name cannot be empty" });
        patch.name = name;
      }
      if (typeof body.instructions === "string") patch.instructions = body.instructions.trim().slice(0, 8000);
      if (typeof body.status === "string") {
        if (!["draft", "active", "paused"].includes(body.status)) return json(400, { error: "status must be draft, active, or paused" });
        patch.status = body.status;
      }
      if (body.settings !== undefined) {
        if (!validSettings(body.settings)) return json(400, { error: "settings must be a JSON object" });
        patch.settings = body.settings;
      }
      if (!Object.keys(patch).length) return json(400, { error: "No valid fields to update" });
      patch.updated_at = new Date().toISOString();
      const { data, error } = await access.client.from("agents").update(patch)
        .eq("id", agentMatch[1]).eq("organization_id", access.orgId)
        .select("id,name,instructions,status,settings,created_at,updated_at").maybeSingle();
      if (error) throw error;
      if (!data) return json(404, { error: "Agent not found" });
      return json(200, { ok: true, agent: data });
    }

    if (agentMatch && req.method === "DELETE") {
      const { data, error } = await access.client.from("agents").delete()
        .eq("id", agentMatch[1]).eq("organization_id", access.orgId).select("id").maybeSingle();
      if (error) throw error;
      if (!data) return json(404, { error: "Agent not found" });
      return json(200, { ok: true, deleted: true, id: data.id });
    }

    if (path === "/v1/connections" && req.method === "GET") {
      const { data, error } = await access.client.from("whatsapp_connections")
        .select("id,label,provider,status,phone_number,created_at,updated_at")
        .eq("organization_id", access.orgId).order("created_at", { ascending: false }).limit(50);
      if (error) throw error;
      return json(200, { connections: data || [] });
    }

    // Create a connection record only. A record is not a linked WhatsApp device.
    if (path === "/v1/connections" && req.method === "POST") {
      if (access.authType !== "supabase_user") {
        return json(403, { error: "Sign in to create a connection" });
      }
      const body = await req.json().catch(() => ({}));
      const label = typeof body.label === "string" ? body.label.trim().slice(0, 80) : "";
      if (!label) return json(400, { error: "Connection label is required" });
      const { count, error: countError } = await access.client.from("whatsapp_connections")
        .select("id", { count: "exact", head: true })
        .eq("organization_id", access.orgId);
      if (countError) throw countError;
      if ((count || 0) >= 20) return json(409, { error: "Connection limit reached", limit: 20 });
      const { data, error } = await access.client.from("whatsapp_connections").insert({
        organization_id: access.orgId,
        label,
        provider: "pending_setup",
        status: "pending",
        metadata: { setup: "transport_required", qrAvailable: false, pairingCodeAvailable: false }
      }).select("id,label,provider,status,phone_number,created_at,updated_at").single();
      if (error) throw error;
      return json(201, {
        ok: true,
        connection: data,
        qrAvailable: false,
        pairingCodeAvailable: false,
        note: "Connection record created. No WhatsApp device has been linked."
      });
    }

    const connectionMatch = path.match(/^\\/v1\\/connections\\/([0-9a-f-]{36})$/i);
    if (connectionMatch && req.method === "DELETE") {
      if (access.authType !== "supabase_user") {
        return json(403, { error: "Sign in to disconnect a channel" });
      }
      const { data, error } = await access.client.from("whatsapp_connections")
        .update({ status: "disconnected", updated_at: new Date().toISOString() })
        .eq("id", connectionMatch[1]).eq("organization_id", access.orgId)
        .select("id,status").maybeSingle();
      if (error) throw error;
      if (!data) return json(404, { error: "Connection not found" });
      return json(200, { ok: true, connection: data });
    }

    if (path === "/v1/connections/qr/devices" && req.method === "POST") {
      return json(501, {
        error: "A supported WhatsApp connection transport is not configured",
        qrAvailable: false,
        pairingCodeAvailable: false,
        note: "No QR or pairing code is generated by this API."
      });
    }

    return json(404, { error: "API route not found" });
  } catch (error) {
    console.error("Request failed:", error);
    return json(500, { error: "Request failed. Check the function logs for details." });
  }
});
