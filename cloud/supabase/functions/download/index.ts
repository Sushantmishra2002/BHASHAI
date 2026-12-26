const file={"size":60430427,"chunk":3145728,"parts":["1b6b71e8b0e0cc1560997a88b0b01b363a320b49ab4d21dff81e9334d0be60d7","a75f12cad9d19d9422d537ac518d63fcea2755f7e0acda5a3ec24729f5e44051","432addfc0f0c16c3b97a2191871ed488d61d5e9bcb65a032f68863cafe5fa557","e983fa8e0da7491619109f3f00899fb2b1c81cd99ecf874e5b4305437f83cc12","1683daad135b021581beec1470cdcb9148bb922cf99999bf90dde78bd3a0df10","e47dfbddfce167d27c3897cc246422cca6bd6a01f0c9c3db709e981a52886829","f588178d149d75a078c15c49b5ed497fae579c16f7449ce5e235f4fc031ea8fb","86e85c84dee963f53a3218622316c4db323810af715cac06237662cd9b9252ca","f4c98537a6d48549d924c56c8e03b197ec06c291d88a14619e9730a16a7501e9","287a04d63e7a4c8a847fba317d09e5323702efdefeb42a3594f3c0394a796168","2992f8293abb5adde0f751239ce0cf1c1bd9b905df2ec8a61c519d51b539ef0a","d01fc3caede08f416df6ae919223338ee4eab84ad4376e7e3a45cadb5f1ac6f7","6fd90d349b0a6fe8c4d314d92597c341cb6b910bd2d25e8fd3fab142ed935896","8057a2e8c9e305c2d7316cdd732340c89a9c36fe72ee08abe90f38f6dbaf881b","aabd4aea549a96e7545ed633242efb124ca62a25c92da22ea03ba3b4d806b93c","4ddea733a17fa79843fbd552b7af77c7895dbd18c564f9981ef1eef11cf0f0a6","6e5d4c6dda9192bfc7bbf0a9e40eb7ba591df6c8629087a990a1afa7b2b5933f","224ba3ce1fde9777ebb12bcda8f921fa62a0a5b171bd4c7cfde338bb6d821d2f","01faf5458cd0983641a79d94c985505328b888ce87477890cfb14c4be3d41118","d35206a47a744a37638289cdccf3677bfc41c4d3e5158aeeaeb19d88ef7172bc"],"hash":"4e93fd71237e22024278f52d3a488b2c8d92948ec594451996465c936d3fa03d"}
const bucket="bhshai-releases-v1"
const root=Deno.env.get("SUPABASE_URL")+"/storage/v1/"
const key=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")||""
const auth={apikey:key,Authorization:"Bearer "+key}
const path=(i:number)=>"object/"+bucket+"/3-5-0/"+file.parts[i]+".bin"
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
