import {webSearch,freeAllowance} from "../supabase/functions/bhshai/search.js"
import assert from 'node:assert/strict'
const account={current_plan:"Researcher",paygo_limit:0,paygo_usage:0,plan_usage:3,plan_limit:1000}
assert(freeAllowance({account}))
for(const patch of [{plan_usage:1000},{current_plan:"Bootstrap"},{paygo_limit:5},{plan_limit:null},{paygo_usage:1}]){
 let calls=0
 const r=await webSearch("today news","test",async()=>{calls++;return Response.json({account:{...account,...patch}})})
 assert.equal(calls,1);assert.equal(r.reason,"allowance")
}
assert(!freeAllowance({account,key:{limit:9,usage:9}}))
let calls=0
const r=await webSearch("today news","test",async(url,options)=>{
 calls++
 if(url.endsWith("/usage"))return Response.json({account})
 const b=JSON.parse(options.body)
 assert.equal(b.search_depth,"basic");assert.equal(b.auto_parameters,false);assert.equal(b.topic,"news")
 return Response.json({results:[{url:"https://example.com/item",title:"title",content:"text"},{url:"http://example.com/",content:"unsafe"}]})
})
assert.equal(calls,2);assert.equal(r.items.length,1)
console.log("Free-only search, usage, pay-as-you-go refusal and HTTPS sources passed.")
