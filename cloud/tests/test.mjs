import assert from "node:assert/strict"
import {handle} from "../supabase/functions/bhshai/api.js"
import {PGlite} from "@electric-sql/pglite"
import {readFile} from "node:fs/promises"
const db=new PGlite()
await db.exec("BEGIN;"+await readFile(new URL("../supabase/migrations/20261224161255_bhshai_accounts_and_friends.sql",import.meta.url),"utf8")+"COMMIT;")
await db.exec(await readFile(new URL("../supabase/migrations/20261225132428_mutual_voice_calls.sql",import.meta.url),"utf8"))
await db.exec(await readFile(new URL("../supabase/migrations/20261225182630_friend_notifications.sql",import.meta.url),"utf8"))
await db.exec(await readFile(new URL("../supabase/migrations/20261225190000_call_alerts.sql",import.meta.url),"utf8"))
await db.exec(await readFile(new URL("../supabase/migrations/20261226063800_call_media_and_profile_photos.sql",import.meta.url),"utf8"))
const alerts=()=>api("notifications")
const unread=async()=>(await api("notifications?count=1")).unread
const env={testing:true,DB:{
 async query({text,values}){
   const r=await db.query(text,values)
   return {rows:r.rows,count:r.affectedRows}
 },
 batch:stmts=>db.transaction(async tx=>{for(const {text,values} of stmts)await tx.query(text,values)})
}}
const mail=new Map()
let outage=false
globalThis.fetch=async(url,o)=>{
 assert.equal(url,"https://email.droomdazlean.com/send")
 const body=JSON.parse(o.body)
 assert.equal(o.headers["X-API-Key"],fakeKey)
 mail.set(body.to,body.html.match(/<h1>(\d{6})/)[1])
 return Response.json({status:outage?"error":"sent"})
}
let token="",ip="test"
async function api(p,data,method=data?"POST":"GET",status=200){
 const r=await handle(new Request("https://test.invalid/functions/v1/bhshai/v1/"+p,{headers:{Authorization:"Bearer "+token,"CF-Connecting-IP":ip},method,body:data?JSON.stringify(data):undefined}),env)
 const j=await r.json();assert.equal(r.status,status,p+" "+j.detail);return j
}
const password=crypto.randomUUID()
const fakeKey="dds_em_"+crypto.randomUUID()
assert.equal((await api("health")).emailConfigured,false)
await api("send-code",{email:"test@example.test",purpose:"register"},"POST",503)
env.DDS_API_KEY=fakeKey
assert.equal((await api("health")).emailConfigured,true)
for(const username of ["too_late","too_many","late_ticket"]){
 ip=username
 const request={email:username+"@example.test",purpose:"register"}
 const {challenge}=await api("send-code",request)
 const attempt={...request,challenge,code:mail.get(request.email)}
 const expire=()=>db.query("UPDATE bhshai.verification SET expires=0 WHERE email=$1",[request.email])
 if(username==="late_ticket"){
   const {ticket}=await api("verify-code",attempt)
   await expire()
   await api("register",{...request,username,password,ticket},"POST",403)
   continue
 }
 if(username==="too_late")await expire()
 else for(let i=0;i<5;i++)await api("verify-code",{...attempt,code:attempt.code==="111111"?"222222":"111111"},"POST",400)
 await api("verify-code",attempt,"POST",400)
}
console.log("OTP and ticket expiry and five-attempt limit passed.")
async function signup(username,purpose="register"){
 const email=username+"@example.test";ip=username+purpose
 const req={email,purpose}
 await api(purpose,{email,username,password},"POST",403)
 const {challenge}=await api("send-code",req)
 assert.equal(challenge.length,64)
 await api("send-code",req,"POST",429)
 const code=mail.get(email)
 const args={...req,challenge,code}
 await api("verify-code",{...args,code:code==="222222"?"111111":"222222"},"POST",400)
 const {ticket}=await api("verify-code",args)
 assert(ticket)
 await api("verify-code",args,"POST",400)
 const auth={email,ticket,password,username}
 const result=await api(purpose,auth)
 await api(purpose,auth,"POST",403)
 return result
}
outage=true
await api("send-code",{email:"lost@example.test",purpose:"register"},"POST",503)
outage=false
await api("friends/inbox",null,"GET",401)
await api("web-search",{query:"current news"},"POST",401)
const a=await signup("alex"),b=await signup("bala"),c=await signup("coco")
console.log("OTP delivery failure, required verification, retry throttling and replay protection passed.")
token=a.token
const login=await api("login",{username:a.email,password})
assert.equal(login.id,a.id)
await api("profile",{name:"Alex",email:"other@example.test"},"PUT")
assert.equal((await api("profile")).email,a.email)
const data={request_id:"test",days:30,title:"Study",tasks:[{task:"Math",done:false}]}
const entry=await api("plans",data)
await api("favorites/"+entry.id+"?value=true",{},"PUT")
assert((await api("history")).items[0].favorite)
await api("entries",{private:true})
const people=kind=>api("friends/people?kind="+kind)
const action=(k,id,m="PUT")=>api("friends/"+k+"?peer="+id,m==="DELETE"?null:{},m)
const chat=id=>"friends/chat?peer="+id
const msg={body:"こんにちは साथी 👋",nonce:crypto.randomUUID()}
const search=await people("search&q=ba")
assert.equal((await people("search&q=b_")).items.length,0)
assert.equal(search.items[0].username,"bala");assert(!JSON.stringify(search).includes("@"))
const getPic=(auth,peer,v)=>handle(new Request("https://test.invalid/bhshai/v1/friends/photo?peer="+peer+"&v="+v,{headers:{Authorization:"Bearer "+auth}}),env)
token=b.token
await api("photo",{photo:"/9j/AQ=="},"PUT")
token=a.token
const photoUser=(await people("search&q=ba")).items[0]
assert.ok(photoUser.photo && !photoUser.avatar && !photoUser.email)
assert.equal((await getPic("",b.id,photoUser.photo)).status,401)
assert.equal((await getPic(token,b.id,photoUser.photo)).status,200)
assert.equal((await api(chat(b.id))).person.photo,photoUser.photo)
token=b.token
await api("photo",{photo:"/9j/Ag=="},"PUT")
token=a.token
const changedPhoto=(await api(chat(b.id))).person.photo
assert.notEqual(changedPhoto,photoUser.photo)
assert.equal((await getPic(token,b.id,photoUser.photo)).status,404)
assert.equal((await getPic(token,b.id,changedPhoto)).status,200)
token=b.token
await api("photo",null,"DELETE")
token=a.token
assert.equal((await getPic(token,b.id,changedPhoto)).status,404)
assert.equal((await api(chat(b.id))).person.photo,null)
token=b.token
await api("photo",{photo:"/9j/Aw=="},"PUT")
token=a.token
const lastPhoto=(await api(chat(b.id))).person.photo
await api(chat(b.id),msg,"POST",403)
await action("follow",b.id)
assert.equal((await people("following")).items[0].id,b.id)
await api(chat(b.id),msg,"POST",403)
token=b.token
assert.equal((await people("followers")).items[0].id,a.id)
assert.equal((await alerts()).items[0].kind,"follow")
assert.equal(await unread(),1)
await api("history/"+entry.id,null,"GET",404)
assert.equal((await api("export")).items.length,0)
const first=await api(chat(a.id),msg)
assert.equal(first.seq,(await api(chat(a.id),msg)).seq)
token=a.token
const inbox=()=>api("friends/inbox")
assert.equal((await inbox()).items[0].unread,1)
assert.equal(await unread(),1)
assert.equal((await alerts()).items[0].kind,"message")
assert.equal((await api(chat(b.id))).items[0].body,msg.body)
await api("friends/read?peer="+b.id,{seq:first.seq})
assert.equal((await inbox()).items[0].unread,0)
assert.equal(await unread(),0)
const reply=await api(chat(b.id),{body:"OK",nonce:crypto.randomUUID()})
assert.equal((await api(chat(b.id)+"&after="+first.seq)).items.length,1)
assert.equal((await api(chat(b.id)+"&before="+reply.seq)).items.length,1)
token=c.token
assert.equal((await api(chat(a.id))).items.length,0)
assert.equal((await inbox()).items.length,0)
token=b.token
const voice=(action,body,status=200)=>api("calls/"+action,body,"POST",status)
const incoming=()=>api("calls/incoming")
await voice("start",{peer:a.id},403)
await action("follow",a.id)
env.publicKey="public-test"
const listenerB=await api("calls/listen")
assert.ok(/^ring-[0-9a-f]{64}$/.test(listenerB.topic))
token=a.token
assert.notEqual((await api("calls/listen")).topic,listenerB.topic)
const vapid=(await api("push/key")).key
assert.equal(vapid.length,87)
assert.equal((await api("push/key")).enabled,false)
for(const endpoint of ["http://web.push.apple.com/invalid","https://fcm.googleapis.com.evil.example/fcm/send/some-random-token","https://local.invalid/path","https://web.push.apple.com:8443/a-notification-token"]){
 await api("push/device",{endpoint},"POST",400)
}
const endpoint="https://web.push.apple.com/test-incoming-call-device"
await api("push/device",{endpoint})
assert.equal((await api("push/key")).enabled,true)
const normalFetch=globalThis.fetch
let sent=0
globalThis.fetch=async(url,options)=>{
 assert.equal(url,endpoint)
 assert.equal(options.redirect,"error")
 assert.equal(options.body.length,0)
 const authorization=options.headers.Authorization
 assert.ok(authorization.endsWith("k="+vapid))
 const [head,payload,sig]=authorization.slice(8).split(",")[0].split(".")
 const key=await crypto.subtle.importKey("raw",Buffer.from(vapid,"base64url"),{name:"ECDSA",namedCurve:"P-256"},false,["verify"])
 assert.ok(await crypto.subtle.verify({name:"ECDSA",hash:"SHA-256"},key,Buffer.from(sig,"base64url"),new TextEncoder().encode(head+"."+payload)))
 assert.equal(JSON.parse(Buffer.from(payload,"base64url")).aud,"https://web.push.apple.com")
 sent++
 return new Response(null,{status:410})
}
token=b.token
const ring=await voice("start",{peer:a.id})
assert.equal(sent,1)
globalThis.fetch=normalFetch
assert.equal((await db.query("select * from bhshai.push_devices")).rows.length,0)
console.log("Per-session call topics, push registration, gateway restrictions, signed empty wakeup and expired endpoint removal passed.")
assert.equal(ring.state,"ringing")
const {id}=ring
await voice("accept",{id},409)
await voice("start",{peer:a.id},409)
token=c.token
assert.equal((await incoming()).state,"idle")
await voice("accept",{id},409)
assert.equal((await voice("pulse",{id})).state,"ended")
await voice("end",{id})
token=a.token
assert.equal((await incoming()).peer,b.id)
await voice("accept",{id})
token=login.token
await voice("accept",{id},409)
assert.equal((await voice("pulse",{id})).state,"ended")
token=b.token
const sdp="v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=ice-ufrag:test\r\na=fingerprint:sha-256 00:00\r\n"
await voice("signal",{id,sdp:sdp+"m=video 9\r\n"},400)
await voice("signal",{id,sdp})
token=a.token
assert.equal((await voice("pulse",{id})).remote,sdp)
await voice("signal",{id,sdp:sdp+"a=sendrecv\r\n"})
token=b.token
assert.ok((await voice("pulse",{id})).remote.includes("sendrecv"))
await voice("pulse",{id,connected:true})
assert.equal((await db.query("SELECT offer FROM bhshai.voice_calls")).rows[0].offer,null)
await action("follower",a.id,"DELETE")
assert.equal((await voice("pulse",{id})).state,"ended")
token=a.token
await action("follow",b.id)
for(const [dial,answer] of [["native","web"],["native","native"],["web","native"],["web","web"]]){
 ip=crypto.randomUUID()
 const call=await voice("start",{peer:b.id,media:dial})
 token=b.token
 assert.equal((await voice("pulse",{id:call.id})).secret,undefined)
 await voice("accept",{id:call.id,media:answer})
 if(dial==="web"&&answer==="web"){
  assert.equal((await voice("pulse",{id:call.id})).media,"web")
  await voice("relay",{id:call.id})
 }
 const result=await voice("pulse",{id:call.id})
 assert.equal(result.media,"relay")
 assert.equal(Buffer.from(result.secret,"base64").length,32)
 token=c.token
 assert.equal((await voice("pulse",{id:call.id})).secret,undefined)
 token=a.token
 assert.equal((await voice("pulse",{id:call.id})).secret,result.secret)
 await voice("end",{id:call.id})
 assert.equal((await voice("pulse",{id:call.id})).secret,undefined)
}
console.log("Native and browser call negotiation, fallback, media access restricted to accepted sessions and cleanup passed.")
const next=await voice("start",{peer:b.id})
token=b.token
await voice("end",{id:next.id})
assert.equal((await incoming()).state,"idle")
assert.equal((await alerts()).items.some(x=>x.kind==="missed"),false)
const stale=await voice("start",{peer:a.id})
await db.query("UPDATE bhshai.voice_calls SET expires=0")
token=a.token
await voice("accept",{id:stale.id},409)
const missed=(await alerts()).items.filter(x=>x.kind==="missed")
assert.equal(missed.length,1)
assert.equal(missed[0].peer,b.id)
token=c.token
await api("notifications/read",{seq:missed[0].seq})
assert.equal(await unread(),0)
token=a.token
assert.equal((await alerts()).items[0].read,false)
await api("notifications/read",{through:missed[0].seq})
assert.equal(await unread(),0)
const cancelled=await voice("start",{peer:b.id})
await voice("end",{id:cancelled.id})
await voice("end",{id:cancelled.id})
token=b.token
assert.equal((await alerts()).items.filter(x=>x.kind==="missed").length,1)
token=a.token
console.log("New followers, deduplicated messages, read state, isolated notifications, declines and offline missed calls passed.")
assert.equal((await incoming()).state,"idle")
await voice("start",{peer:b.id})
token=b.token
console.log("Mutual-only calling, busy, expiry, decline, cross-account and device isolation, SDP exchange and unfollow termination passed.")
await action("block",a.id)
assert.equal((await alerts()).items.length,0)
assert.equal((await db.query("SELECT * FROM bhshai.voice_slots")).rows.length,0)
await voice("start",{peer:a.id},403)
assert.equal((await people("blocked")).items.length,1)
token=a.token
assert.equal((await getPic(token,b.id,lastPhoto)).status,404)
console.log("Signed-in non-follower photo lookup, refresh, deletion and blocked denial passed.")
await api(chat(b.id),null,"GET",404)
await api(chat(b.id),msg,"POST",404)
assert.equal((await inbox()).items.length,0)
token=b.token
await action("block",a.id,"DELETE")
assert.equal((await people("following")).items.length,0)
console.log("Profile, study history, account isolation, social lists, permission checks, direct messages, duplicate prevention, unread counts, pagination and blocking passed.")
token=a.token
const reset=await signup("alex","recover")
await api("profile",null,"GET",401)
token=reset.token
await api("account",{current:password},"DELETE")
assert.equal((await db.query("SELECT COUNT(*)::int n FROM bhshai.messages")).rows[0].n,0)
assert.equal((await db.query("SELECT COUNT(*)::int n FROM bhshai.activity")).rows[0].n,0)
await api("profile",null,"GET",401)
console.log("Verified password reset, revocation and deletion passed.")

await db.close()
