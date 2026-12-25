const file={"size":66932469,"chunk":3145728,"parts":["1b6b71e8b0e0cc1560997a88b0b01b363a320b49ab4d21dff81e9334d0be60d7","681bff7adfd14b8c4864a5d7908ff9133b94057104399d36e044b37f0d095caa","f40efd7bf1ac1ed891f16cc409cc0f57747018455b8fbe4571aec9e466faef1d","d647517e09104989823ab3f30f00924378fe5143800e426fe390ed63b51f4926","908bd700f1d8e10785f6e5ed61089d0ddac1ae695aa6ce232500328d0215a5ba","0f49ba0d67f5dd6e91efff07e61b4a0e06850a453e9463cb2bd2c4b4fa4eb3f8","0f1521c186d823ccc6eb752cac841e2ad3d2cb578f81a90cd5cab54b859456d8","45392c6499ea5e0bdb60a31600a6c2f4ef49f1f7e8e0d4fbe657a5d4e66da49c","73b8d46b64d4fc2725f8900702aefbd70d41283d4eb9f9411806fb54636a0b1f","82e12459e489c71a77d60652324f9d41eecc4b91e0fd4bffeee640101ac02b50","607f50494938f412c6bfb3680e4b6f14e0b4a94f040ef47705b622d9d1790eef","bb78862e872e446bda3e46b60b8c3d67ca98007eb07f2de5e92b198a05be4cfb","a413d9abd6894e3cb2037cea152b01aedc40ecd48737e1fa91ab47e141165fb8","27a71a9ff9e326ddf1c4205c1a4ef6a9ad0b49e83eee11bfdf54f9aedc185f95","d11d59a352b7ef8e2166d9fe936a56a28267d0b3a1c3e83e57d421143202e67f","e29d59e6f1e425e495b99e50002437545140399f40757b8cf15e909ef4863697","85a5fc96d5e74196af94b96c298a5b4a321503ad7d44bda1da5fb9e7be849025","22a36fc38855330c9482e31ef7c9ddc7a303af7bb32d31d218c884897fb50e1e","d8480fc814aec930b0a847aaea163b880210704ad2170bb3d9864e774ce37825","b7cc58e1900f60676a8d0300f08c7b0a96101db6967b1d0600b4989a00e7b7ac","ac86ff6ac3e8516f1bfa0c049c84d986d7e87a4280305b3063e5d392418b77d8","781a46e7e72d76a4f7840fcfcbdafc54f3786da9c3367d8c6b3f294b9eecac7e"],"hash":"b177a2af74a985a79fbf3b4a8503c6c70991cee988d975a88a731abccddde198"}
const bucket="bhshai-releases-v1"
const root=Deno.env.get("SUPABASE_URL")+"/storage/v1/"
const key=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")||""
const auth={apikey:key,Authorization:"Bearer "+key}
const path=(i:number)=>"object/"+bucket+"/3-3-0/"+file.parts[i]+".bin"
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
