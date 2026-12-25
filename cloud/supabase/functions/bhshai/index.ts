import postgres from "npm:postgres@3.4.7"
import { database } from "./database.js"
import { handle } from "./api.js"

const url = Deno.env.get("SUPABASE_DB_URL")
if (!url) throw new Error("Database configuration missing")
const client = postgres(url, { prepare:false, max:1, idle_timeout:10, connect_timeout:10, ssl:"require" })
const DB = database(client)
Deno.serve((request:Request) => handle(request, {DB, publicKey:Deno.env.get("SUPABASE_ANON_KEY"), TAVILY_API_KEY:Deno.env.get("TAVILY_API_KEY")?.trim(), DDS_API_KEY:Deno.env.get("DDS_API_KEY")?.trim()}))
