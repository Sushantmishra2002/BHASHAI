const file={"chunk":3145728,"size":60205014,"hash":"756258b94f152a4691d74491853ba4b5d7867db19e7b45d017dcd430c1cb3957","parts":["1b6b71e8b0e0cc1560997a88b0b01b363a320b49ab4d21dff81e9334d0be60d7","3e4180127e221a6caeb6db4ef1a1649949be007ef1363eca4c46869452bc926e","199520da07e70322b1323e42d79e696483c3453914bff6706fe92ea139fe5b5e","93e45e9b1426196f49e93d61be512a7f8715ddf3a052ece2e88a7cc9f6bac6b2","9e65f626de6bab8e4975f225a988b5fc3dca09c3ff17cf51ebe367b8f8d83ffb","818bd63d2ca6a66cfb5ae9cd7e54c0f1ea9b0d596f305ca26f722bec0975b774","292f74a620ad70a6ee46584e56b88a4b37c98174a4df7c5957874d1ec6505c16","7fc80756638b46088c929eabc1aef6ceca533780ae5f8c1942964e443a364085","e0a0863e629424ea7310d86390c4e1ba410a539c6e26276b578fcc5c29ad28a3","d543cf298fb680a64aa80d80f14c9a1b70493d64f2e78f5f67be612ca905b44b","f6082937c0fa65f79c77d63f93bd9e3761da4321d824cab1f306de6cae2ebd64","14627d6c02263d426d08505bad290b3654358963f82c2813dfbe8aa014b530ed","05f506067ee9fe6e0a231b3f6d4f99dc72665feccca92cbabdd4873c9a811ff6","f9d6286c53e6416f5dfcb2048e7e8ab60e2931b9136180379ed1748c3fc96cca","cf0b47c72ab2a46bbdd7417fa32d0d52a7206844ba529fca394f301d4542aac5","0226b5c3aceae1ec109e3d35120e4e7a149580daf207f8ab934250b1d27a6695","7981c63704d99e3ce9e9ccf5da77a6bb4d75f8e7ec0942b9e56b63915776658d","ca8ec29fd2b5ec5b1e07400af936cfb3b21160d719287b8c80daf5190a653ad5","a5888fcdee73a8a5efec724ea201e2a7ebd8980cf19f81487c9df05e4669b7ea","97755278782cfe8429f03f14ec4f2f556fd999e873b6ffdd8b216e18fdfc4c03"]}
const bucket="bhshai-releases-v1"
const root=Deno.env.get("SUPABASE_URL")+"/storage/v1/"
const key=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")||""
const auth={apikey:key,Authorization:"Bearer "+key}
const path=(i:number)=>"object/"+bucket+"/3-2-0/"+file.parts[i]+".bin"
const hash=async (b:ArrayBuffer)=>Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",b)),x=>x.toString(16).padStart(2,"0")).join("")
const error=(status:number)=>new Response(null,{status,headers:{"Cache-Control":"no-store"}})
const name="BHSHAI-Connect.apk"
const etag='"'+file.hash+'"'
async function part(i:number,signal:AbortSignal){
 for(let attempt=0;attempt<2;attempt++){
  try{
   const r=await fetch(root+path(i).replace("object/","object/authenticated/"),{headers:auth,signal:AbortSignal.any([signal,AbortSignal.timeout(15000)]),redirect:"error"})
   if(r.ok){
    const data=await r.arrayBuffer()
    if(await hash(data)===file.parts[i])return new Uint8Array(data)
   }else await r.body?.cancel()
  }catch{}
  if(signal.aborted)break
 }
 return null
}
Deno.serve(async req=>{
 const p=new URL(req.url).pathname.replace(/^\/download(?=\/|$)/,"")
 if(p!==""&&p!=="/"&&p!=="/"+name)return error(404)
 if(req.method!=="GET"&&req.method!=="HEAD")return error(405)
 const h=new Headers({
    "Content-Type":"application/vnd.android.package-archive",
    "Content-Disposition":'attachment; filename="'+name+'"',
    "Accept-Ranges":"bytes",
    "Cache-Control":"public, max-age=3600, no-transform",
    "X-Content-Type-Options":"nosniff", "ETag":etag
 })
 if(req.headers.get("If-None-Match")===etag)return new Response(null,{status:304,headers:h})
 let lo=0,hi=file.size-1,status=200
 const range=req.headers.get("Range")
 if(range&&(!req.headers.has("If-Range")||req.headers.get("If-Range")===etag)){
    const m=/^bytes=(\d*)-(\d*)$/i.exec(range)
    if(!m||(!m[1]&&!m[2]))return error(400)
    lo=m[1]?Number(m[1]):Math.max(0,file.size-Number(m[2]))
    if(m[1]&&m[2])hi=Math.min(Number(m[2]),hi)
    if(lo>hi)return new Response(null,{status:416,headers:{"Content-Range":"bytes */"+file.size}})
    h.set("Content-Range","bytes "+lo+"-"+hi+"/"+file.size)
    status=206
 }
 h.set("Content-Length",String(hi-lo+1))
 if(req.method==="HEAD")return new Response(null,{status,headers:h})
 const stop=new AbortController()
 let next=Math.floor(lo/file.chunk)
 const end=Math.floor(hi/file.chunk)
 const pending:Promise<Uint8Array|null>[]=[]
 let scheduled=next
 function fill(){while(pending.length<3&&scheduled<=end)pending.push(part(scheduled++,stop.signal))}
 fill()
 if(!await pending[0]){stop.abort();return error(503)}
 const body=new ReadableStream<Uint8Array>({
   async pull(controller){
    const b=await pending.shift()
    if(!b){stop.abort();controller.error(new Error("Could not load package"));return}
    const offset=next*file.chunk
    controller.enqueue(b.subarray(Math.max(0,lo-offset),Math.min(b.length,hi-offset+1)))
    if(++next>end)controller.close()
    else fill()
   },
   cancel(){stop.abort()}
 })
 return new Response(body,{status,headers:h})
})
