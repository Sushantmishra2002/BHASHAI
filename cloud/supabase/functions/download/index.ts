const file={"size":60242667,"chunk":3145728,"parts":["1b6b71e8b0e0cc1560997a88b0b01b363a320b49ab4d21dff81e9334d0be60d7","434b3cd5a72cb327080b5feb729b2ad126e1ef336b174589e9de7209d587ee61","9a91401012984e43ea7a43b3a403eec384111ed7bcf63bcf2e21d62f3b76cc36","9c5790c7365311a23d9909aa5910e92a70046f6daa3b0d619e81b17de474c0f6","4bde6ab4ccc06c455e0b98ec73f7c83fab2acced7193cd56af793b2c2fb53271","aa4cc6379862650c426cac49d71c4177426cf4efe6f724deaf4228706b4c54df","b23fbae7fe72ae1a1a29bfede61f51107cd602867e7ba4809961d45013451b1e","1a0b438a61c65de1302c66867d1d4f0ce3b2fbaa9a4ad204d8fecd4f8e5f5c41","53aebf25a19c0e0b95ba40fabc5fefca9e2ffcc7411ec68c37bcb0739bdb18c4","e43bbebc91676b06ed584fea314940d065871ba0fe8c2538dc5200c902bce655","74f1ae30da04854bf200a43c6dfa8a24e7275289bb11fe3f2d4d4596f023f6b3","eb23c2d0636625e3ff780b07209aa114349b8e378a5071c0153a2c4e4a7bcd82","d79d05af0a368b9c4b6c6a826def96fb400c5080377a16b832904056c0211bfa","9dc3d9a99069cbb64516ffb379e37003af05f1c277b9623792b38446c5d3746e","5b55af9b179198173a434b277bda0c51b7ae1803937bddb22bcf387d27084eec","95ddb2e31a297c897e4732f5dac408f9e960ba4d652dcf2248b6579dafa6d3a7","5d1db7088cf07daa68db37944c24291a66a818a0729c4af44ec1c580d79d924b","e3a867e73a5222f903ea69a7ebda876c3e338fb217967ac8b27f2e1311e2aa51","af057161e055e961338538fa5b1cabd7e89a68e78a946d21eca90e06914df1a4","fb9a7d9e1963bd291d98f5b0cbae70865d1f23f3da67f5cb28fea94eb801d623"],"hash":"75b02631c7bb80e4298baace84fa3ed79ea1f6b5130c5f37500b38df39717eaf"}
const bucket="bhshai-releases-v1"
const root=Deno.env.get("SUPABASE_URL")+"/storage/v1/"
const key=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")||""
const auth={apikey:key,Authorization:"Bearer "+key}
const path=(i:number)=>"object/"+bucket+"/3-6-0/"+file.parts[i]+".bin"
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
