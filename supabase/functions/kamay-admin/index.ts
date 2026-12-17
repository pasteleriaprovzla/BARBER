import { handle } from "./handler.mjs";

Deno.serve((req: Request) => handle(req, {
  digest: Deno.env.get("KAMAY_ADMIN_SHA256"),
  url: Deno.env.get("SUPABASE_URL"),
  serverKey: Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")
}));
