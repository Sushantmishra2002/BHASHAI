// Basic searches only. Fail closed when the free plan cannot be confirmed.
export function freeAllowance({account:a,key:k}={}){
  return !!a && /^(researcher|free)( plan| tier)?$/i.test(a.current_plan||"")
    && Number.isInteger(a.plan_usage)&&a.plan_usage>=0
    && Number.isInteger(a.plan_limit)&&a.plan_limit>0&&a.plan_limit<=1000&&a.plan_usage<a.plan_limit
    && (a.paygo_limit===0||a.paygo_limit===null) && !a.paygo_usage
    && (k?.limit==null || (Number.isInteger(k.limit)&&Number.isInteger(k.usage)&&k.usage<k.limit))
}

export async function webSearch(query,secret,send=fetch){
  const empty=reason=>({items:[],reason})
  if(!secret)return empty("disabled")
  const headers={Authorization:"Bearer "+secret,"Content-Type":"application/json"}
  try{
    const usage=await send("https://api.tavily.com/usage",{headers,redirect:"error",signal:AbortSignal.timeout(4500)})
    if(!usage.ok)return empty("usage")
    const plan=await usage.json()
    if(!freeAllowance(plan))return empty("allowance")
    const news=/\b(news|headlines|breaking)\b/i.test(query)
    const body={query,search_depth:"basic",auto_parameters:false,topic:news?"news":"general",
      max_results:5,include_answer:false,include_raw_content:false,include_images:false,
      include_published_date:true,...(news?{time_range:"week"}:{})}
    const result=await send("https://api.tavily.com/search",{method:"POST",headers,body:JSON.stringify(body),redirect:"error",signal:AbortSignal.timeout(8500)})
    if(!result.ok)return empty("search")
    const raw=await result.json()
    const items=[]
    for(const r of (raw.results||[]).slice(0,5)){
      let url
      try{url=new URL(r.url)}catch{continue}
      if(url.protocol!=="https:"||url.username||url.password||url.href.length>800||!url.hostname.includes(".")||!r.content?.trim())continue
      const date=r.published_date?.slice(0,45)
      items.push({url:url.href,title:String(r.title||url.hostname).slice(0,160),
        excerpt:(date?"Published "+date+". ":"")+r.content.replace(/\s+/g," ").trim().slice(0,1200)})
    }
    return {items}
  }catch{return empty("unavailable")}
}
