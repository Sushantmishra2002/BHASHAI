// Empty Web Push wakeups expose no names, session tokens, call IDs or media.
// Browser-supplied endpoints are limited to known push gateways, without redirects.
export function pushURL(s){
  if(typeof s!=="string"||s.length>1800)return false
  try{
    const u=new URL(s)
    return u.origin==="https://"+u.hostname&&!u.username&&!u.password&&!u.hash&&!u.search&&
     ((u.hostname==="web.push.apple.com"&&/^\/[\w-]{16,}$/.test(u.pathname))||
      (u.hostname==="fcm.googleapis.com"&&/^\/fcm\/send\/[\w:-]{16,}$/.test(u.pathname))||
      (u.hostname==="updates.push.services.mozilla.com"&&/^\/wpush\/v\d+\/[\w=-]{16,}$/.test(u.pathname)))
  }catch{return false}
}
const bytes=s=>new TextEncoder().encode(s)
const b64=a=>btoa(String.fromCharCode(...new Uint8Array(a))).replaceAll("+","-").replaceAll("/","_").replace(/=+$/,"")
const part=o=>b64(bytes(JSON.stringify(o)))
const alg={name:"ECDSA",namedCurve:"P-256"}
async function config(one,run){
  const query="SELECT public_key,private_key FROM bhshai.push_config WHERE id=1"
  let c=await one(query)
  if(!c){
    const keys=await crypto.subtle.generateKey(alg,true,["sign","verify"])
    await run("INSERT INTO bhshai.push_config VALUES(1,$1,$2) ON CONFLICT DO NOTHING",
     b64(await crypto.subtle.exportKey("raw",keys.publicKey)),JSON.stringify(await crypto.subtle.exportKey("jwk",keys.privateKey)))
    c=await one(query)
  }
  return c
}
export async function subscription({m,path,authHash,b,check,one,run,json}){
  if(m==="GET"&&path==="push/key"){
    const c=await config(one,run)
    return json({key:c.public_key,enabled:!!await one("SELECT 1 FROM bhshai.push_devices WHERE session_hash=$1",authHash)})
  }
  check(m==="POST"&&path==="push/device")
  if(b.disable===true)await run("DELETE FROM bhshai.push_devices WHERE session_hash=$1",authHash)
  else{
    check(pushURL(b.endpoint),"Unsupported notification service.")
    await run("INSERT INTO bhshai.push_devices VALUES($1,$2) ON CONFLICT(session_hash) DO UPDATE SET endpoint=excluded.endpoint",authHash,b.endpoint)
  }
  return json({ok:true})
}
const cache=new Map()
async function authorization(c,origin){
  const now=Math.floor(Date.now()/1000)
  const old=cache.get(origin)
  if(old&&old.key===c.public_key&&old.until>now)return old.value
  const key=await crypto.subtle.importKey("jwk",JSON.parse(c.private_key),alg,false,["sign"])
  const data=part({typ:"JWT",alg:"ES256"})+"."+part({aud:origin,exp:now+43200,sub:"https://sushantmishra2002.github.io/BHASHAI/"})
  const signature=await crypto.subtle.sign({name:"ECDSA",hash:"SHA-256"},key,bytes(data))
  const value="vapid t="+data+"."+b64(signature)+", k="+c.public_key
  cache.set(origin,{key:c.public_key,value,until:now+36000})
  return value
}
export async function wake(peer,id,rows,one,run){
  const devices=await rows("SELECT d.endpoint FROM bhshai.push_devices d JOIN bhshai.sessions s ON s.hash=d.session_hash JOIN bhshai.voice_calls v ON v.callee=s.owner WHERE v.id=$1 AND v.callee=$2 AND v.answering IS NULL AND v.expires>$3 AND s.expires>$3 LIMIT 10",id,peer,Date.now())
  if(!devices.length)return
  const c=await config(one,run)
  await Promise.allSettled(devices.map(async({endpoint})=>{
    if(!pushURL(endpoint))return
    const auth=await authorization(c,new URL(endpoint).origin)
    const r=await fetch(endpoint,{method:"POST",headers:{Authorization:auth,TTL:"30",Urgency:"high",Topic:"incoming-call"},
      body:new Uint8Array(0),redirect:"error",signal:AbortSignal.timeout(5000)})
    await r.body?.cancel()
    if([404,410].includes(r.status))await run("DELETE FROM bhshai.push_devices WHERE endpoint=$1",endpoint)
  }))
}
