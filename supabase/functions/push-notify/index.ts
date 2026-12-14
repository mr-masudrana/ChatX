// Sends a push to the other members of a chat when a new message is inserted.
// Triggered by a Supabase Database Webhook on public.messages (INSERT).
// The message text is encrypted, so the notification only says that a message arrived.
import { createClient } from "npm:@supabase/supabase-js@2";

type Account = { client_email: string; private_key: string; project_id: string };

function pemToDer(pem: string): Uint8Array {
  const b64 = pem.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "");
  return Uint8Array.from(atob(b64), (c) => c.charCodeAt(0));
}

function b64url(data: Uint8Array | ArrayBuffer | string): string {
  const bytes =
    typeof data === "string"
      ? new TextEncoder().encode(data)
      : data instanceof Uint8Array
      ? data
      : new Uint8Array(data);
  let s = "";
  for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

// OAuth access token for the Firebase Cloud Messaging API, from the service account
async function accessToken(acc: Account): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  const header = b64url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = b64url(
    JSON.stringify({
      iss: acc.client_email,
      scope: "https://www.googleapis.com/auth/firebase.messaging",
      aud: "https://oauth2.googleapis.com/token",
      iat: now,
      exp: now + 3600,
    }),
  );
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemToDer(acc.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const sig = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    key,
    new TextEncoder().encode(`${header}.${claims}`),
  );
  const assertion = `${header}.${claims}.${b64url(sig)}`;
  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  if (!res.ok) throw new Error(`token request failed: ${res.status}`);
  return (await res.json()).access_token as string;
}

Deno.serve(async (req) => {
  // Only the database webhook (which sends the shared secret) may call this function
  const expected = Deno.env.get("WEBHOOK_SECRET");
  if (expected && req.headers.get("x-webhook-secret") !== expected) {
    return new Response("forbidden", { status: 403 });
  }

  const body = await req.json();
  const record = body?.record;
  if (!record?.conversation_id || !record?.sender_id) {
    return new Response("ignored");
  }

  const db = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
  );

  // Everyone in the chat except the sender
  const { data: members } = await db
    .from("conversation_members")
    .select("user_id")
    .eq("conversation_id", record.conversation_id)
    .neq("user_id", record.sender_id);
  const userIds = (members ?? []).map((m) => m.user_id as string);
  if (userIds.length === 0) return new Response("no recipients");

  const { data: mutes } = await db
    .from("muted_users")
    .select("user_id")
    .eq("muted_user_id", record.sender_id);
  const mutedBy = new Set((mutes ?? []).map((m) => m.user_id as string));
  const recipients = userIds.filter((id) => !mutedBy.has(id));
  if (recipients.length === 0) return new Response("all recipients muted");

  const { data: tokens } = await db
    .from("push_tokens")
    .select("token")
    .in("user_id", recipients);
  if (!tokens || tokens.length === 0) return new Response("no devices");

  const { data: sender } = await db
    .from("profiles")
    .select("display_name, username")
    .eq("id", record.sender_id)
    .maybeSingle();
  const senderName = (sender?.display_name as string) || (sender?.username as string) || "ChatX";

  const acc: Account = JSON.parse(Deno.env.get("FIREBASE_SERVICE_ACCOUNT")!);
  const access = await accessToken(acc);

  let sent = 0;
  let removed = 0;
  for (const t of tokens) {
    const res = await fetch(
      `https://fcm.googleapis.com/v1/projects/${acc.project_id}/messages:send`,
      {
        method: "POST",
        headers: {
          Authorization: `Bearer ${access}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          message: {
            token: t.token,
            notification: { title: "ChatX", body: "New message" },
            data: {
              conversation_id: record.conversation_id as string,
              sender_id: record.sender_id as string,
              sender_name: senderName,
            },
            android: {
              priority: "HIGH",
              notification: { channel_id: "messages" },
            },
          },
        }),
      },
    );
    if (res.ok) {
      sent++;
    } else {
      const err = await res.text();
      // The device uninstalled the app or the token expired: forget it
      if (err.includes("UNREGISTERED") || err.includes("INVALID_ARGUMENT")) {
        await db.from("push_tokens").delete().eq("token", t.token);
        removed++;
      }
    }
  }
  return new Response(`sent ${sent}, removed ${removed}`);
});
