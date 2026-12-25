const file={"size":60421562,"chunk":3145728,"parts":["1b6b71e8b0e0cc1560997a88b0b01b363a320b49ab4d21dff81e9334d0be60d7","a75f12cad9d19d9422d537ac518d63fcea2755f7e0acda5a3ec24729f5e44051","127477ff30f43067e0164b48fe23ef4bda47c3d59c528c854eb21a43649d6649","e11b9ce8b9f5c5015f9cc4f98fc166ba0c0d0870e98aaca0a86c626df5042a25","f6003c7fe8291ff8429a5b292343170076fa0cbe498650873b2866b4c7ebd0e6","4527ffd536f4477663fb60046be33a3865a8fb28e40e13b28d9d31e8a992cf07","8ffe7a7d776f44b8017781ace40e6ccaff57067db7d8821338a8df8cc2f791f2","80061d26fd63c34ea3a784fdaf9c23156b6b8bbedc58d66a1398f50d8e216995","24769abfe0179340373ec9eda06bbf02cd9d0d8cfc33a883f4f9d7d002700951","0d2ebb181e6f50622d73ff84f799dc68a716da826e6c68746a946ff236568916","9ab04ce8bdbc6da3ff74ff322c0495294d5ccb4f7c109ab0c04caaf43729b84a","78aa14e8e5bf63a9449374c0495e37df15f1b180a0e0029833ab4d68a8353fd2","9fc7f3530719ec08fadc76a94791556e3207427f4370b1c051e479e1f9c8d123","ff8c836a10695f14676c15c68b62da829cf62962b94951e18524d274ca18ec83","f6707e573869b77446249c7a28469a1ffe7b8d4d7327d8c5eaf3d5219dd204c5","4a5c34a9bc684afb4fdb0f4cbbfc580f4cab4f46c7097428837ee6ae01afb714","d1c6954c4e1e8dd29d9b2151e93884ec0387862421608ad4373d72e97843c549","5ac6d811ca42572c8a59e39b14d27092095f273bc8915b44cc9ed556bf209882","561538096276ae6f62948b9f41fe0f70fef5298739b2a5f303a3645334d20889","012edc1e99ee64e32b051289dafe023e2b0617ab76665c587ce9b4461e716c53"],"hash":"edfcca4ad4f711dcb82715654761d16f26fe8f9aa3690691839c7a2a923cf715"}
const bucket="bhshai-releases-v1"
const root=Deno.env.get("SUPABASE_URL")+"/storage/v1/"
const key=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")||""
const auth={apikey:key,Authorization:"Bearer "+key}
const path=(i:number)=>"object/"+bucket+"/3-4-1/"+file.parts[i]+".bin"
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
