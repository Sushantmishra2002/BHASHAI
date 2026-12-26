const file={"size":60314470,"chunk":3145728,"parts":["1b6b71e8b0e0cc1560997a88b0b01b363a320b49ab4d21dff81e9334d0be60d7","434b3cd5a72cb327080b5feb729b2ad126e1ef336b174589e9de7209d587ee61","7700c42bb07bf99c5ba5c309bc20cc5459b594b98cccd2f6fe05fb5c95620371","d8637e4d9d1ea7dba1cbddee0598d37f352ff6172dfdd5997a76317894d144c9","fc2a7915584b656cfa1aecae56add71b9141e54f7f08fa932fef88e8bd2c01a6","7e133e67d4bdfec90c0480232957e53389596d642f7aa950cf9b7fd7c79afe62","d6835f34217484c745d1c9faecc1ef0b06e9dcd8e8d64179c1f897a9db08dd1f","41004669d7438c405a853e70ccd1fba0b377ed6bfee3b400c0cdfaf4cb47bd49","c769615ae488d92a21ef307190684e0f58a2cc7a2d002c68a6c57daca3db2868","c7b758732a0cc0b60d67b75a0b451e8bc5dd9873c694db0c24c76ff095d86adc","d20eba3319eeb90a4e1c9c550dcb179f65b41695d628966ef389e7ad352bcab3","3e10fe5d95fad9550e176c440068b84461723cbdf7e8a02e7191c2cdb1c2ae20","664f4cd0025c93dc48c1e31b65b3542ebaa759d3381dde6ce70e44996d5b6fd8","23e5a15e7a1025d1dab9c4658ab96863e124ef8eef5ce80478f10b8c0943a500","3e0b0cc8b35fb68a7bc697cb70d641f1f2f8468de0e674a1df4045300a8e9986","851f7897ce84f8c73791c4cdcc62711e846c2d3184f928f3abdb8ba856b001ef","8d565dd0be67c44f88cdf0669f20d3f0c1ac317163d48b8cca4b9c6774cbc322","bb96b6b5dd1480a7db1db4ee5857e0b7c2e1353b98f4aa45712b09b71a81987b","ca92543fc60a60e26c317bfb1c96396c20c3b4694873d363ed1b9f0be70dc77b","57853baf3ee8b28014afda5617b8bbcfb7ce11bdea6a3ba3ff6ba0196251b26b"],"hash":"2c844138a74e5a11b9cce45b4332c46aef08cec26ed1132fd3ca11532d47aa49"}
const bucket="bhshai-releases-v1"
const root=Deno.env.get("SUPABASE_URL")+"/storage/v1/"
const key=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")||""
const auth={apikey:key,Authorization:"Bearer "+key}
const path=(i:number)=>"object/"+bucket+"/3-6-2/"+file.parts[i]+".bin"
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
