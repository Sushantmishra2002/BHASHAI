const file={"size":66252802,"chunk":3145728,"parts":["1b6b71e8b0e0cc1560997a88b0b01b363a320b49ab4d21dff81e9334d0be60d7","4f8b6d3d72ef973eada7e36c26e8d6c2197db085c2cfeecbc1cc892ebd31b678","dbe232997764b75958b642107e9dc86cdd995fd6888c956c9944a3ac25ff8c71","5aa76370f24ffcf034b37e7e1b6c73ec713b9721913e682513d3e36b7e794163","0c056529dc69d0663cc3fbebd92647d7a67752e28386b84553d3ad30c5f1c211","8412ebe01697564d15287ab7653dbb0e061b6f9e7ad3761a84423d05e3e2183b","b09b157bf861f61aff3cf33ecf28c8f2d71d2c679d21dc9ac35d6e65d4b7feba","4cf12400b39f4efdd49e4a4581c7e46c834c79e0da8271ca80d61dbaec1c03c4","d9afbebfa7afe655248e52c43543bff7522b288850a4b979d5863874b33a00ad","87570c3f7f9d0aa3b9b76bd248f670154eea38c63209fc282284e22b4c12d090","1fcc44cca7907a9e6cd6db538a1644d95ecc1881a6357694e39e7ba5506f09bf","40a418f37ac990442de8639da887b6279dae3b36decf448e0a5e9f11143ab2aa","e7a15ec8298171b9cf166c70ce66e46596c5fb5c9d9195258e6cf0abf444f39b","319218ee8354c79934abcf3f4b2b34e981ebf9eae7e2273ebe697903d77ba328","312c7e03a4d98b9d5505aa776e79ab4f0f772fdbffcd622e0b4da3d4ec63d64e","53c1da797b3b71b46600aa3415053ec003295be5372c3a972aba22c5312b8a2f","022f0a2c6df9490cea84247ee4264ab2813fc5508904691521d298f716d60259","0537a71897c05b0dc7f75be8f3bac4534d9bbe374987a5c7497a07ba5faec786","719a2c3fce9c34077dc80afd68c1f666742cd07d12a6bb4fa97147a8fbae2a0c","3ab97d5c552b1ef463e07cef1feb16a5d9c8da8f242cf634956991d8a047c842","f3b70b9283898594a6b73fbbb84393804e906619353573ff1a36d468a93ff3cf","078e79190de316f3a23093339cc3bf02c807f52aa732f6303c4d7e7822afaaf0"],"hash":"4bfb5e9e3939e5535715f789863f048cf00fc93698e66b3db76dfa6ad5492eda"}
const bucket="bhshai-releases-v1"
const root=Deno.env.get("SUPABASE_URL")+"/storage/v1/"
const key=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")||""
const auth={apikey:key,Authorization:"Bearer "+key}
const path=(i:number)=>"object/"+bucket+"/3-4-0/"+file.parts[i]+".bin"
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
