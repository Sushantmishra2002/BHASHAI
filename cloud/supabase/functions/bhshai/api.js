import {subscription,wake} from "./push.js"
import {notifications} from "./notifications.js"
import {browserRequest,webTools} from "./browser.js"
import {calls} from "./calls.js"
import {webSearch} from "./search.js"
const json=(v,status=200)=>Response.json(v,{status,headers:{'cache-control':'no-store','x-content-type-options':'nosniff'}})
function check(ok,msg="Invalid request",status=400){if(!ok)throw Object.assign(new Error(msg),{status})}
const id=()=>crypto.randomUUID()
const hex=b=>Array.from(new Uint8Array(b),v=>v.toString(16).padStart(2,"0")).join("")
const token=()=>hex(crypto.getRandomValues(new Uint8Array(32)))
const enc=s=>new TextEncoder().encode(s)
const digest=async s=>hex(await crypto.subtle.digest("SHA-256",enc(s)))
async function password(value,salt=id()){
  const key=await crypto.subtle.importKey("raw",enc(value),"PBKDF2",false,["deriveBits"])
  const result=await crypto.subtle.deriveBits({name:"PBKDF2",salt:enc(salt),iterations:100000,hash:"SHA-256"},key,256)
  return salt+"."+hex(result)
}
async function valid(s,stored){
  if(typeof s!=="string"||!stored||s.length>160)return false
  const v=await password(s,stored.split(".")[0])
  let diff=v.length^stored.length
  for(let i=0;i<v.length;i++)diff|=v.charCodeAt(i)^stored.charCodeAt(i)
  return diff===0
}
const programs=["B.E. Computer Science and Engineering","Computer Science and Engineering (AI & ML)"].map((course,i)=>({
  id:"sece-"+i,name:"Sri Eshwar College of Engineering",course,location:"Coimbatore, Tamil Nadu",
  url:"https://sece.ac.in/programmes/",checked:"2026-12-18",year:null,exam:null,type:null,fee:null
}))
const show=r=>({id:r.id,request_id:r.request_id,kind:r.kind,title:r.title,language:r.language,updated:r.updated,favorite:!!r.favorite,data:JSON.parse(r.data)})
const summary=r=>({id:r.id,username:r.username,email:r.email,profile:JSON.parse(r.profile),preferences:JSON.parse(r.preferences),photo:!!r.avatar})
const registered=["text","voice","chat","plan","document","comparison"]
function shape(k,d){
  const str=x=>typeof x==="string"
  const list=(l,f)=>Array.isArray(l)&&l.length<=500&&l.every(f)
  if(!d||typeof d!=="object")return false
  if(k==="plan")return [30,90].includes(d.days)&&list(d.tasks,x=>str(x?.task)&&typeof x.done==="boolean")
  if(k==="document")return list(d.pages,x=>str(x?.text)&&(x.output===undefined||str(x.output)))&&d.pages.length>0&&d.pages.length<=30
  if(k==="chat")return (d.files===undefined||list(d.files,str)&&d.files.length<=30&&d.files.join("").length<=80000)&&list(d.turns,x=>str(x?.content)&&["user","assistant"].includes(x.role)&&(!x.citations||list(x.citations,c=>str(c?.text))))
  if(k==="comparison")return list(d.schools,x=>programs.some(p=>p.id===x?.id&&x.url===p.url&&x.checked===p.checked))
  return str(d.text)&&str(d.output)
}
async function route(req,env){
 const url=new URL(req.url), q=url.searchParams,m=req.method, now=Date.now()
 const requestPath=url.pathname.replace(/^\/(?:functions\/v1\/)?bhshai(?=\/|$)/,"")
 if((!requestPath||requestPath==="/")&&m==="GET")return json({service:"BHSHAI Connect",version:"3.5.0"})
 check(requestPath.startsWith("/v1/"),"Not found",404)
 const path=requestPath.slice(4)
 const sql=(text,...values)=>({text,values})
 const query=(text,...p)=>env.DB.query(sql(text,...p))
 const one=async(...args)=>(await query(...args)).rows[0]
 const run=async(...args)=>(await query(...args)).count
 const rows=async(...args)=>(await query(...args)).rows
 if(path==="health"&&m==="GET"){
   await one("SELECT id FROM bhshai.accounts WHERE id='-'")
   return json({product:"BHASHAI",displayName:"BHSHAI",status:"ready",version:4,emailConfigured:!!env.DDS_API_KEY,searchConfigured:!!env.TAVILY_API_KEY})
 }
 const credentials=["login","recover","register","send-code","verify-code"].includes(path)
 async function throttle(group,limit){
   const key=await digest(group+"|"+(req.headers.get("cf-connecting-ip")||req.headers.get("x-forwarded-for")?.split(",")[0].trim()||"shared"))
   const window=Math.floor(now/60000)
   const r=await one("INSERT INTO bhshai.attempts(key,bucket,n) VALUES($1,$2,1) ON CONFLICT(key) DO UPDATE SET n=CASE WHEN attempts.bucket=excluded.bucket THEN attempts.n+1 ELSE 1 END,bucket=excluded.bucket RETURNING n",key,window)
   check(r.n<=limit,"Wait a minute and retry.",429)
   if(r.n===1)await run("DELETE FROM bhshai.attempts WHERE bucket<$1",window-5)
 }
 let account,authHash
 if(credentials){
   check(m==="POST")
   await throttle("access",18)
 }else{
   const auth=req.headers.get("authorization")||""
   check(/^Bearer [a-f0-9]{64}$/.test(auth),"Please sign in.",401)
   authHash=await digest(auth.slice(7))
   account=await one("SELECT a.id,a.username,a.email,a.pass,a.profile,a.preferences," + (path==="photo"||path==="export"?"a.avatar":"(a.avatar IS NOT NULL) AS avatar") + " FROM bhshai.accounts a JOIN bhshai.sessions s ON a.id=s.owner WHERE s.hash=$1 AND s.expires>$2",authHash,now)
   check(account&&account.email,"Session expired. Sign in again.",401)
   if(path==="profile"&&m==="GET")await run("UPDATE bhshai.sessions SET expires=$1 WHERE hash=$2 AND expires<$3",now+90*86400000,authHash,now+80*86400000)
   if(m!=="GET")await throttle("write",150)
 }
 const owner=account?.id
 let b={}
 if(["POST","PUT"].includes(m)||path==="account"){
   const limit=credentials||path==="web-search"?4096:620000
   check(Number(req.headers.get("content-length")||0)<=limit,"Request too large",413)
   const reader=req.body?.getReader()
   let n=0,s="",dec=new TextDecoder()
   if(reader)for(;;){const chunk=await reader.read();if(chunk.done)break;n+=chunk.value.length;check(n<=limit,"Request too large",413);s+=dec.decode(chunk.value,{stream:true})}
   try{b=JSON.parse(s+dec.decode()||"{}")}catch{check(false,"Invalid JSON")}
   check(b&&typeof b==="object"&&!Array.isArray(b))
 }
 if(credentials){
   const email=String(b.email||"").trim().toLowerCase()
   const username=String(b.username||"").trim().toLowerCase()
   const purpose=path==="register"?"register":path==="recover"?"recover":b.purpose
   const invalid="This code is invalid or expired. Request a new code if needed."
   const registeredEmail=/^[a-z0-9._%+-]{1,64}@[a-z0-9-]+(?:\.[a-z0-9-]+)+$/
   if(path!=="login"){
     check(registeredEmail.test(email)&&email.length<=254&&!email.includes(".."),"Enter a valid email address.")
     check(["register","recover"].includes(purpose))
   }
   if(path==="send-code"){
     await throttle("mail",5)
     const apiKey=env.DDS_API_KEY
     check(apiKey,"Verification email is awaiting provider setup. Please try again later.",503)
     const challenge=token(),key=await digest(challenge)
     const exists=await one("SELECT id FROM bhshai.accounts WHERE email=$1",email)
     if((purpose==="register")===!!exists)return json({challenge})
     const digits=new Uint32Array(1)
     do{crypto.getRandomValues(digits)}while(digits[0]>=4294000000)
     const otp=String(digits[0]%1000000).padStart(6,"0")
     const proof=await digest(challenge+"|"+otp)
     await run("DELETE FROM bhshai.verification WHERE expires<=$1",now)
     const made=await run("INSERT INTO bhshai.verification(email,purpose,challenge,proof,sent,expires) VALUES($1,$2,$3,$4,$5,$6) ON CONFLICT(email) DO UPDATE SET challenge=excluded.challenge,purpose=excluded.purpose,proof=excluded.proof,sent=excluded.sent,expires=excluded.expires,tries=0,ready=0 WHERE verification.sent<=$7",email,purpose,key,proof,now,now+600000,now-60000)
     check(made,"Wait a minute before requesting another code.",429)
     const action=purpose==="recover"?"reset your password":"create your account"
     let issue="Email delivery is unavailable. Try again later."
     try{
       const mail=await fetch("https://email.droomdazlean.com/send",{method:"POST",redirect:"error",signal:AbortSignal.timeout(18000),headers:{"Content-Type":"application/json","X-API-Key":apiKey},body:JSON.stringify({
         to:email,subject:"Your BHSHAI verification code",from_name:"BHSHAI",
         html:"<h2>BHSHAI</h2><p>Enter this code in BHSHAI to "+action+".</p><h1>"+otp+"</h1><p>It expires in 10 minutes. Never share this code. If you did not request it, ignore this email.</p>"
       })})
       if(mail.status===429)issue="The email service has reached its limit. Please try again later."
       if(mail.status===403)issue="The email provider needs to approve delivery. Please try again later."
       if(!mail.ok||(await mail.json()).status!=="sent")throw Error()
     }catch{
       await run("DELETE FROM bhshai.verification WHERE challenge=$1",key)
       check(false,issue,503)
     }
     return json({challenge})
   }
   if(path==="verify-code"){
     check(/^[a-f0-9]{64}$/.test(b.challenge)&&/^\d{6}$/.test(b.code),invalid)
     const key=await digest(b.challenge),ticket=token()
     const attempt=await one("UPDATE bhshai.verification SET tries=tries+1 WHERE email=$1 AND purpose=$2 AND challenge=$3 AND ready=0 AND expires>$4 AND tries<5 RETURNING proof",email,purpose,key,now)
     check(attempt&&attempt.proof===await digest(b.challenge+"|"+b.code),invalid)
     const ok=await run("UPDATE bhshai.verification SET ready=1,proof=$1,expires=$2 WHERE challenge=$3 AND ready=0",await digest(ticket),now+600000,key)
     check(ok,invalid)
     return json({ticket})
   }
   check(typeof b.password==="string"&&b.password.length>=8&&b.password.length<=128,"Use 8–128 characters for your password.")
   let user
   if(path==="login"){
     user=await one("SELECT id,username,email,pass FROM bhshai.accounts WHERE username=$1 OR email=$2",username,username)
     const ok=await valid(b.password,user?.pass||"placeholder.invalid")
     check(user&&ok&&user.email,"Check your username or email and password.",401)
   }else{
     check(typeof b.ticket==="string"&&/^[a-f0-9]{64}$/.test(b.ticket),"Verify your email first.",403)
     const proof=await digest(b.ticket)
     const verified=await one("SELECT email FROM bhshai.verification WHERE email=$1 AND purpose=$2 AND ready=1 AND proof=$3 AND expires>$4",email,purpose,proof,now)
     check(verified,"Verification expired. Request a new code.",403)
     if(path==="register"){
       check(/^[a-z0-9_][a-z0-9_.-]{2,31}$/.test(username)&&!username.includes(".."),"Choose a valid username.")
       check(!await one("SELECT id FROM bhshai.accounts WHERE username=$1 OR email=$2",username,email),"Choose another username or sign in.",409)
     }
     const pass=await password(b.password)
     const claim=await one("DELETE FROM bhshai.verification WHERE email=$1 AND purpose=$2 AND proof=$3 AND ready=1 AND expires>$4 RETURNING email",email,purpose,proof,Date.now())
     check(claim,"Verification expired. Request a new code.",403)
     if(path==="register"){
       user={id:id(),username,email}
       const saved=await run("INSERT INTO bhshai.accounts(id,username,email,pass,recovery,profile,created) VALUES($1,$2,$3,$4,$5,$6,$7) ON CONFLICT DO NOTHING",user.id,username,email,pass,"",JSON.stringify({name:username,role:"Student"}),now)
       check(saved,"This email or username is in use.",409)
     }else{
       user=await one("SELECT id,username,email FROM bhshai.accounts WHERE email=$1",email)
       check(user,"Account unavailable.",403)
       await env.DB.batch([sql("UPDATE bhshai.accounts SET pass=$1 WHERE id=$2",pass,user.id),sql("DELETE FROM bhshai.sessions WHERE owner=$1",user.id)])
     }
   }
   const secret=token(),hash=await digest(secret)
   await env.DB.batch([sql("DELETE FROM bhshai.sessions WHERE expires<=$1",now),sql("INSERT INTO bhshai.sessions(hash,owner,expires) VALUES($1,$2,$3)",hash,user.id,now+90*86400000)])
   return json({id:user.id,username:user.username,email:user.email,token:secret})
 }

 if(path.startsWith("browser/")&&m==="POST")return webTools({path,b,throttle,owner,check,json})
 if(path==="notifications"||path==="notifications/read")return notifications({path,m,b,owner,q,now,check,rows,one,run,json})
 if(path==="calls/listen"&&m==="GET"){
   check(!!env.publicKey,"Call alerts unavailable.",503)
   return json({topic:"ring-"+await digest("call-v1|"+authHash),key:env.publicKey})
 }
 if(path.startsWith("push/"))return subscription({m,path,authHash,b,check,one,run,json})
 if(path.startsWith("calls/")){
   const notify=(peer,id)=>{
     const task=wake(peer,id,rows,one,run).catch(()=>{})
     if(globalThis.EdgeRuntime?.waitUntil)globalThis.EdgeRuntime.waitUntil(task)
     else return task
   }
   return calls({path,m,b,owner,authHash,now,check,one,run,throttle,json,notify,publicKey:env.publicKey})
 }
 if(path==="web-search"&&m==="POST"){
   check(typeof b.query==="string"&&b.query.trim().length>=2&&b.query.length<=400,"Enter a short search question.")
   await throttle("search",10)
   return json(await webSearch(b.query.trim(),env.TAVILY_API_KEY))
 }
 if(path.startsWith("friends/")){
   const avatar="CASE WHEN a.avatar IS NOT NULL THEN COALESCE(a.photo_tag,a.id) END"
   const fields="a.id,a.username,"+(q.get("kind")==="blocked"?"NULL":avatar)+" AS photo, EXISTS(SELECT 1 FROM bhshai.follows f WHERE f.fan=$1 AND f.creator=a.id)::int AS following, EXISTS(SELECT 1 FROM bhshai.follows f WHERE f.creator=$1 AND f.fan=a.id)::int AS follower"
   const allowed="a.id<>$1 AND NOT EXISTS(SELECT 1 FROM bhshai.blocks b WHERE (b.owner=$1 AND b.peer=a.id) OR (b.peer=$1 AND b.owner=a.id))"
   if(path==="friends/people"&&m==="GET"){
     const kind=q.get("kind"),term=(q.get("q")||"").trim().toLowerCase()
     const offset=Math.max(0,Math.min(100000,Number.parseInt(q.get("offset"))||0))
     if(kind==="search")check(/^[a-z0-9._-]{2,32}$/.test(term),"Enter at least two characters.")
     const filter={followers:"EXISTS(SELECT 1 FROM bhshai.follows WHERE fan=a.id AND creator=$1)",following:"EXISTS(SELECT 1 FROM bhshai.follows WHERE fan=$1 AND creator=a.id)",search:"a.username LIKE (replace($2, '_', '!_') || '%') ESCAPE '!'",blocked:"EXISTS(SELECT 1 FROM bhshai.blocks WHERE owner=$1 AND peer=a.id)"}
     check(Object.hasOwn(filter,kind))
     const list=await rows("SELECT "+fields+" FROM bhshai.accounts a WHERE "+(kind==="blocked"?"1=1":allowed)+" AND "+filter[kind]+" ORDER BY a.username LIMIT 51 OFFSET "+offset,owner,...(kind==="search"?[term]:[]))
     return json({items:list.slice(0,50),more:list.length>50})
   }
   if(path==="friends/inbox"&&m==="GET"){
     const list=await rows("WITH recent AS (SELECT CASE WHEN sender=$1 THEN recipient ELSE sender END peer,MAX(seq) AS latest FROM bhshai.messages WHERE sender=$1 OR recipient=$1 GROUP BY peer) SELECT "+fields+",m.body,m.sent,m.sender,m.seq,(SELECT count(*) FROM bhshai.messages z WHERE z.sender=a.id AND z.recipient=$1 AND z.seq>COALESCE((SELECT seen FROM bhshai.receipts r WHERE r.owner=$1 AND r.peer=a.id),0))::int AS unread FROM recent JOIN bhshai.accounts a ON a.id=recent.peer JOIN bhshai.messages m ON m.seq=recent.latest WHERE "+allowed+" ORDER BY m.seq DESC LIMIT 51 OFFSET "+Math.max(0,Math.min(100000,Number.parseInt(q.get("offset"))||0)),owner)
     return json({items:list.slice(0,50),more:list.length>50})
   }
   const peer=q.get("peer")||""
   check(/^[a-z0-9-]{36}$/.test(peer)&&peer!==owner,"Choose another account.")
   if(path==="friends/block"&&m==="DELETE"){
     await run("DELETE FROM bhshai.blocks WHERE owner=$1 AND peer=$2",owner,peer)
     return json({})
   }
   if(path==="friends/photo"&&m==="GET"){
     const pic=await one("SELECT a.avatar FROM bhshai.accounts a WHERE a.id=$2 AND "+allowed+" AND "+avatar+"=$3",owner,peer,q.get("v")||"")
     check(pic?.avatar,"No photo",404)
     return new Response(Uint8Array.from(atob(pic.avatar),c=>c.charCodeAt(0)),{headers:{"content-type":"image/jpeg","cache-control":"private, no-store","x-content-type-options":"nosniff"}})
   }
   const person=await one("SELECT "+fields+" FROM bhshai.accounts a WHERE a.id=$2 AND "+allowed,owner,peer)
   check(person,"This account is unavailable.",404)
   if(path==="friends/block"&&m==="PUT"){
     await env.DB.batch([sql("INSERT INTO bhshai.blocks VALUES($1,$2) ON CONFLICT DO NOTHING",owner,peer),sql("DELETE FROM bhshai.follows WHERE (fan=$1 AND creator=$2) OR (fan=$3 AND creator=$4)",owner,peer,peer,owner)])
     return json({})
   }
   if(path==="friends/follow"&&m==="PUT"){
     await run("INSERT INTO bhshai.follows SELECT $1,a.id,$3 FROM bhshai.accounts a WHERE a.id=$2 AND "+allowed+" ON CONFLICT DO NOTHING",owner,peer,now)
     return json({})
   }
   if(path==="friends/follow"&&m==="DELETE"){
     await run("DELETE FROM bhshai.follows WHERE fan=$1 AND creator=$2",owner,peer)
     return json({})
   }
   if(path==="friends/follower"&&m==="DELETE"){
     await run("DELETE FROM bhshai.follows WHERE fan=$1 AND creator=$2",peer,owner)
     return json({})
   }
   // A follow allows the followed person to start a thread. A reply is possible once they do.
   const permit="(EXISTS(SELECT 1 FROM bhshai.follows WHERE fan=$2 AND creator=$1) OR (EXISTS(SELECT 1 FROM bhshai.follows WHERE fan=$1 AND creator=$2) AND EXISTS(SELECT 1 FROM bhshai.messages WHERE sender=$2 AND recipient=$1)))"
   if(path==="friends/chat"&&m==="POST"){
     check(typeof b.body==="string"&&b.body.trim()&&b.body.length<=3000&&typeof b.nonce==="string"&&/^[a-z0-9-]{36}$/.test(b.nonce),"Send 1–3,000 characters.")
     const record=await one("INSERT INTO bhshai.messages(sender,recipient,body,sent,nonce) SELECT $1,a.id,$3,$4,$5 FROM bhshai.accounts a WHERE a.id=$2 AND "+allowed+" AND "+permit+" ON CONFLICT(sender,nonce) DO NOTHING RETURNING seq,sender,body,sent",owner,peer,b.body.trim(),now,b.nonce)
     const sent=record||await one("SELECT seq,sender,body,sent FROM bhshai.messages WHERE sender=$1 AND recipient=$2 AND nonce=$3",owner,peer,b.nonce)
     check(sent,"Only a follower can receive a new message. Ask them to follow you back.",403)
     return json(sent)
   }
   if(path==="friends/chat"&&m==="GET"){
     const before=Number(q.get("before")||0),after=Number(q.get("after")||0)
     check([before,after].every(n=>Number.isSafeInteger(n)&&n>=0)&&!(before&&after))
     const list=await rows("SELECT seq,sender,body,sent FROM bhshai.messages WHERE ((sender=$1 AND recipient=$2) OR (sender=$2 AND recipient=$1)) AND seq>$3 AND seq<$4 ORDER BY seq "+(after?"ASC":"DESC")+" LIMIT 51",owner,peer,after,before||Number.MAX_SAFE_INTEGER)
     const items=list.slice(0,50)
     if(!after)items.reverse()
     const canSend=!!person.follower||!!person.following&&!!await one("SELECT 1 FROM bhshai.messages WHERE sender=$1 AND recipient=$2 LIMIT 1",peer,owner)
     return json({items,person,canSend,more:list.length>50})
   }
   if(path==="friends/read"&&m==="POST"){
     check(Number.isSafeInteger(b.seq))
     await run("INSERT INTO bhshai.receipts SELECT $1,$2,seq FROM bhshai.messages WHERE recipient=$1 AND sender=$2 AND seq=$3 ON CONFLICT(owner,peer) DO UPDATE SET seen=GREATEST(receipts.seen,excluded.seen)",owner,peer,b.seq)
     return json({})
   }
   check(false,"Unknown action",404)
 }

 if(path==="logout"&&m==="POST"){
   if(q.get("all")==="true")await run("DELETE FROM bhshai.sessions WHERE owner=$1",owner)
   else await run("DELETE FROM bhshai.sessions WHERE hash=$1",authHash)
   return json({})
 }
 if((path==="password"&&m==="POST")||(path==="account"&&m==="DELETE")){
   await throttle("password",8)
   check(await valid(b.current,account.pass),"Check your password.",403)
   if(path==="account")await run("DELETE FROM bhshai.accounts WHERE id=$1",owner)
   else{
     check(typeof b.password==="string"&&b.password.length>=8&&b.password.length<=128)
     await env.DB.batch([sql("UPDATE bhshai.accounts SET pass=$1 WHERE id=$2",await password(b.password),owner),sql("DELETE FROM bhshai.sessions WHERE owner=$1",owner)])
   }
   return json({})
 }
 if(path==="profile"&&m==="GET")return json(summary(account))
 if(["profile","preferences"].includes(path)&&m==="PUT"){
   if(path==="profile")delete b.email
   const data=JSON.stringify(b)
   check(data.length<=12000&&Object.values(b).every(v=>typeof v==="string"))
   await run("UPDATE bhshai.accounts SET "+path+"=$1 WHERE id=$2",data,owner)
   return json(summary({...account,[path]:data}))
 }
 if(path==="photo"){
   if(m==="GET"){
      check(account.avatar,"No photo",404)
      return new Response(Uint8Array.from(atob(account.avatar),c=>c.charCodeAt(0)),{headers:{"content-type":"image/jpeg","cache-control":"no-store","x-content-type-options":"nosniff"}})
   }
   check(m==="PUT"||m==="DELETE")
   if(m==="PUT")check(typeof b.photo==="string"&&b.photo.length<=360000&&/^\/9j\/[a-zA-Z0-9+/]+=*$/.test(b.photo),"Choose a smaller JPEG.")
   await run("UPDATE bhshai.accounts SET avatar=$1,photo_tag=$3 WHERE id=$2",m==="PUT"?b.photo:null,owner,m==="PUT"?id():null)
   return json({})
 }
 if(path==="capabilities")return json({pairs:[],ocr:[],chat:false,speech:false,processing:"android"})
 if(path==="colleges"){
   const saved=new Set((await rows("SELECT college FROM bhshai.shortlist WHERE owner=$1",owner)).map(r=>r.college))
   const items=programs.filter(s=>!q.get("budget")&&["q","course","location","exam","type"].every(k=>
      String(s[k==="q"?"name":k]||"").toLowerCase().includes((q.get(k)||"").toLowerCase()))).map(v=>({...v,saved:saved.has(v.id)}))
   return json({items})
 }
 if(path.startsWith("shortlist/")&&m==="PUT"){
   const cid=path.split("/")[1];check(programs.some(x=>x.id===cid))
   await run(q.get("value")==="true"?"INSERT INTO bhshai.shortlist(owner,college) VALUES($1,$2) ON CONFLICT DO NOTHING":"DELETE FROM bhshai.shortlist WHERE owner=$1 AND college=$2",owner,cid)
   return json({})
 }
 if(["entries","plans"].includes(path)&&m==="POST"){
   if(b.private)return json({id:""})
   const kind=path==="plans"?"plan":b.kind
   const data=kind==="plan"?{days:b.days,tasks:b.tasks}:b.data
   check(registered.includes(kind)&&shape(kind,data)&&typeof b.title==="string"&&b.title.length<=200&&/^[\w-]{1,80}$/.test(b.request_id||""),"Check the saved content and its length.")
   const row=await one("INSERT INTO bhshai.activity(id,owner,request_id,kind,title,language,updated,data) VALUES($1,$2,$3,$4,$5,$6,$7,$8) ON CONFLICT(owner,request_id) DO UPDATE SET data=excluded.data,language=excluded.language,updated=excluded.updated,title=CASE WHEN activity.kind='chat' THEN activity.title ELSE excluded.title END WHERE activity.kind=excluded.kind RETURNING id",id(),owner,b.request_id,kind,b.title,String(b.target||"en").slice(0,20),now,JSON.stringify(data))
   check(row,"Use a new entry.",409)
   return json(row)
 }
 if(path==="history"&&m==="DELETE"){
   check(q.get("confirm")==="true")
   await run("DELETE FROM bhshai.activity WHERE owner=$1",owner);return json({})
 }
 if(path==="history"&&m==="GET"||path==="export"&&m==="GET"){
   const all=path==="export",limit=Math.min(50,Math.max(1,Number(q.get("limit"))||50)),offset=Math.max(0,Number(q.get("offset"))||0)
   const items=(await rows("SELECT * FROM bhshai.activity WHERE owner=$1 ORDER BY updated DESC,id LIMIT $2 OFFSET $3",owner,all?null:limit,all?0:offset)).map(show)
   if(!all)return json({items})
   return json({...summary(account),photoBase64:account.avatar||"",items,shortlist:(await rows("SELECT college FROM bhshai.shortlist WHERE owner=$1",owner)).map(r=>r.college)})
 }
 const match=path.match(/^(history|favorites)\/([a-z0-9-]+)$/)
 if(match){
   const key=match[2],row=await one("SELECT * FROM bhshai.activity WHERE id=$1 AND owner=$2",key,owner)
   check(row,"Entry unavailable.",404)
   if(match[1]==="favorites"&&m==="PUT")await run("UPDATE bhshai.activity SET favorite=$1 WHERE id=$2 AND owner=$3",q.get("value")==="true"?1:0,key,owner)
   else if(m==="GET")return json(show(row))
   else if(m==="DELETE")await run("DELETE FROM bhshai.activity WHERE id=$1 AND owner=$2",key,owner)
   else if(m==="PUT")await run("UPDATE bhshai.activity SET title=$1 WHERE id=$2 AND owner=$3",String(b.text||"").slice(0,200),key,owner)
   else check(false)
   return json({})
 }
 check(false,"No such operation",404)
}

export async function handle(req,env){
 return browserRequest(req,async()=>{
 try{return (await route(req,env)) ?? json({detail:"Not found"},404)}
 catch(e){
   if(e.status)return json({detail:e.message},e.status)
   if(env.testing)throw e
   console.error("BHSHAI request failed",e.code?.slice?.(0,5)||"internal")
   return json({detail:"Service unavailable. Try again later."},503)
 }
 })
}
