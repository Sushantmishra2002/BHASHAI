import assert from "node:assert/strict"
const project=process.argv[2] || ""
assert.match(project,/^[a-z0-9]{20}$/,"Supply the public Supabase project reference.")
const base="https://"+project+".supabase.co/functions/v1/bhshai/v1/"
async function request(route,expected,body){
 const r=await fetch(base+route,{redirect:"error",signal:AbortSignal.timeout(30000),method:body?"POST":"GET",headers:{"Content-Type":"application/json"},body:body?JSON.stringify(body):undefined})
 assert.equal(r.status,expected,route+" got HTTP "+r.status)
 return r.json()
}
const info=await request("health",200)
assert.equal(info.displayName,"BHSHAI")
assert.equal(info.status,"ready")
assert.equal((await request("friends/inbox",401)).detail,"Please sign in.")
assert.equal((await request("register",403,{username:"qa_only",email:"qa@example.test",password:crypto.randomUUID()})).detail,"Verify your email first.")
assert.equal(info.emailConfigured,true,"Configure DDS_API_KEY in the Edge Function secrets.")
console.log("Service is reachable. DDS secret present. Anonymous inbox access and unverified registration rejected. No email sent.")
