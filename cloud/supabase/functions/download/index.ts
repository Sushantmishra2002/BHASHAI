const file={"size":66236690,"chunk":3145728,"parts":["1b6b71e8b0e0cc1560997a88b0b01b363a320b49ab4d21dff81e9334d0be60d7","ea9e7f8959d9df1267de7cf8171a82a18e7776c50de4989455baae651d8a658e","1ab1b1495a378cbbfba44b1b9fba54dc131e763e8ede1181c16c31dbc0b5ca54","164c11fe746b61eddbc308f708d92bd32c32707076b1188fc32e07234b2cc063","09d6ee4f4a99c4ca882e5658a90f577958c621e33e8d12fa0309a5cf9095a0a6","c8dfaa7e0a5ec43a061a83c3a983b9a79248c4ce25629542805b0fd0b4335147","17e4b298619630aecfb1e7390d4a8e861d708b92975f1f2a04db7f6e946b6430","460a3eedaa97fee7d876d0b5ab2276ef2941bfbaf5eca0aaeb2745d6ab1091f5","c139086f419c03deefda4811e222670aaf47f11f6066d94b2735e72935a66eb2","2084489d45fdb2a0268a05ba8f19a88b43a7ae0cb5aecb8795833623a9de467b","8a45a11f760015e8be906730f6238fd2a9e6f9ff1fb6777e57c163e141f4aff5","5e6dfcf3f1efa700a8dbee671a22de2eb817b713ac4e0aaa922ef4d51e5fc445","158c1c752640315a0a0b1144429c4cbc61432f9a057b2fc2c4a9c8a06fd204a1","fc6ca29d7d6247a9216f017f74ceb21616d496c46426e1a9f0c77b6f473e47b7","70241870f8b4d782fe8e301634c573abe5d0414c375e4540b96a40c92adde2bb","bb6fafed4c13ff7fc06540740ec734f77bea72f58f33f3ec06298e2f48e27aa7","4a89230065b61d0fb34204df5eab1fa7e2d757bdc2de94f3e7f00f20bcdab737","3f95190424216fe7469c334727d9be5d852d18c1240f461a7ced864a9b69a6ae","01c901f85029220cc346e6a6e64383c2cf75344532d5c493c6342eefb67321f1","9d529ca25addd4bf2a0050424eff1b3efa38b8d34b400bb765e96a08919f658a","a804bbb4a3495ebc28dfa64ff27caad39f05979a56d7da949d465c70f88f4206","a4ed3ae57dd1c66ca68ee1e47c948e756bd3e7a9dc0988bac152b817b5afa72e"],"hash":"f53faedd57d2069053e3e3f8f2c0ef06a32f443d5123e86fdeaa77c4acd7209b"}
const bucket="bhshai-releases-v1"
const root=Deno.env.get("SUPABASE_URL")+"/storage/v1/"
const key=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")||""
const auth={apikey:key,Authorization:"Bearer "+key}
const path=(i:number)=>"object/"+bucket+"/3-3-1/"+file.parts[i]+".bin"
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
