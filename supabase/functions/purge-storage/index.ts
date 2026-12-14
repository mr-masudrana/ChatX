// Removes encrypted files whose messages have been purged (see storage_purge_queue).
// Runs with the service role, which is available inside Edge Functions only.
// Scheduled every 10 minutes from the Supabase Dashboard (Integrations > Cron).
import { createClient } from "npm:@supabase/supabase-js@2";

const BATCH = 200;

Deno.serve(async () => {
  const db = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
  );

  const { data: rows, error: readError } = await db
    .from("storage_purge_queue")
    .select("path")
    .limit(BATCH);
  if (readError) {
    return new Response(`read failed: ${readError.message}`, { status: 500 });
  }
  if (!rows || rows.length === 0) {
    return new Response("nothing to remove");
  }

  const paths = rows.map((r) => r.path as string);

  // Storage API removes the files and their metadata together
  const { error: removeError } = await db.storage.from("attachments").remove(paths);
  if (removeError) {
    return new Response(`remove failed: ${removeError.message}`, { status: 500 });
  }

  const { error: deleteError } = await db
    .from("storage_purge_queue")
    .delete()
    .in("path", paths);
  if (deleteError) {
    return new Response(`queue cleanup failed: ${deleteError.message}`, { status: 500 });
  }

  return new Response(`removed ${paths.length} files`);
});
