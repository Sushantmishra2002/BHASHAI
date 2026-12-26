import {expireCalls} from "./notifications.js"
// Only exchange WebRTC session descriptions. No microphone audio passes through this route.
const uuid=/^[a-f0-9-]{36}$/
export function audioDescription(s){
  if(typeof s!=="string"||s.length>32000||!s.startsWith("v=0\r\n")||s.includes("\0"))return false
  const media=s.split(/\r?\n/).filter(line=>line.startsWith("m="))
  return media.length===1&&media[0].startsWith("m=audio ")&&s.includes("a=fingerprint:sha-256 ")&&s.includes("a=ice-ufrag:")
}
export async function calls({path,m,b,owner,authHash,now,check,one,run,throttle,json,notify,publicKey}){
  const ring=45000, lease=30000
  const mode=b.media==="native"||b.media==="web"?b.media:"rtc"
  const unavailable=()=>json({state:"ended"})
  const incoming=path==="calls/incoming"
  check(incoming?m==="GET":m==="POST","Unsupported call operation.",405)
  if(incoming||path==="calls/start"){
    await expireCalls(run,now)
  }
  if(incoming){
    const r=await one("SELECT v.id,v.caller AS peer,a.username,CASE WHEN a.avatar IS NOT NULL THEN COALESCE(a.photo_tag,a.id) END AS photo,v.expires FROM bhshai.voice_calls v JOIN bhshai.accounts a ON a.id=v.caller WHERE v.callee=$1 AND v.answering IS NULL AND v.expires>$2",owner,now)
    return json(r?{state:"ringing",id:r.id,peer:r.peer,username:r.username,photo:r.photo,remaining:r.expires-now}:{state:"idle"})
  }
  if(path==="calls/start"){
    check(typeof b.peer==="string"&&uuid.test(b.peer)&&b.peer!==owner,"Choose a friend.")
    await throttle("voice:"+owner,6)
    const cid=crypto.randomUUID()
    try{
      const count=await run(
        "WITH newcall AS (INSERT INTO bhshai.voice_calls(id,caller,callee,dialing,expires,caller_alive,callee_alive,caller_media) "+
        "SELECT $1,$2,$3,$4,$5,$6,$6,$7 WHERE EXISTS(SELECT FROM bhshai.follows WHERE fan=$2 AND creator=$3) "+
        "AND EXISTS(SELECT FROM bhshai.follows WHERE fan=$3 AND creator=$2) "+
        "AND NOT EXISTS(SELECT FROM bhshai.blocks WHERE (owner=$2 AND peer=$3) OR (owner=$3 AND peer=$2)) "+
        "RETURNING id,caller,callee) INSERT INTO bhshai.voice_slots(participant,call_id) "+
        "SELECT unnest(ARRAY[caller,callee]) AS participant,id FROM newcall ORDER BY participant",cid,owner,b.peer,authHash,now+ring,now,mode)
      check(count===2,"You must follow each other to call.",403)
    }catch(e){
      if(e.code==="23505")check(false,"One of you is already in a call.",409)
      if(e.code==="23503")check(false,"Call unavailable.",403)
      throw e
    }
    await notify?.(b.peer,cid)
    return json({id:cid,state:"ringing",remaining:ring})
  }
  check(typeof b.id==="string"&&uuid.test(b.id))
  if(path==="calls/end"){
    await run("WITH ended AS (DELETE FROM bhshai.voice_calls WHERE id=$1 AND ((caller=$2 AND dialing=$3) OR (callee=$2 AND (answering IS NULL OR answering=$3))) RETURNING caller,callee,answering,expires) "+
      "INSERT INTO bhshai.notifications(owner,peer,kind,sent) SELECT callee,caller,'missed',least(expires,$4) FROM ended WHERE answering IS NULL AND (caller=$2 OR expires<=$4)",b.id,owner,authHash,now)
    return unavailable()
  }
  if(path==="calls/accept"){
    const key=btoa(String.fromCharCode(...crypto.getRandomValues(new Uint8Array(32))))
    const accepted=await run("UPDATE bhshai.voice_calls SET answering=$1,caller_alive=$2,callee_alive=$2,expires=$3,"+
      "media=CASE WHEN caller_media='native' OR $6='native' THEN CASE WHEN caller_media='rtc' OR $6='rtc' THEN 'upgrade' ELSE 'relay' END "+
      "WHEN caller_media='web' AND $6='web' THEN 'web' ELSE 'rtc' END,media_key=$7 "+
      "WHERE id=$4 AND callee=$5 AND answering IS NULL AND expires>$2",authHash,now,now+lease,b.id,owner,mode,key)
    check(accepted===1,"Call ended or answered on another device.",409)
    return json({state:"accepted"})
  }
  const record=await one("SELECT caller,answering IS NOT NULL AS accepted FROM bhshai.voice_calls WHERE id=$1 AND expires>$2 AND ((caller=$3 AND dialing=$4) OR (callee=$3 AND answering=$4))",b.id,now,owner,authHash)
  if(!record)return unavailable()
  const caller=record.caller===owner
  if(path==="calls/relay"){
    check(record.accepted,"Call not connected.",409)
    await run("UPDATE bhshai.voice_calls SET media='relay',offer=NULL,answer=NULL WHERE id=$1 AND media='web' AND expires>$2",b.id,now)
    return json({ok:true})
  }
  if(path==="calls/signal"){
    check(record.accepted&&audioDescription(b.sdp),"Invalid voice connection.",400)
    const field=caller?"offer":"answer"
    const stored=await run("UPDATE bhshai.voice_calls SET "+field+"=$1 WHERE id=$2 AND expires>$3 AND ("+field+" IS NULL OR "+field+"=$1)"+(caller?"":" AND offer IS NOT NULL"),b.sdp,b.id,now)
    check(stored===1,"Call no longer available.",409)
    return json({state:"accepted"})
  }
  check(path==="calls/pulse","Unknown call action.",404)
  if(!record.accepted)return json({state:"ringing"})
  const self=caller?"caller_alive":"callee_alive",other=caller?"callee_alive":"caller_alive"
  const clear=caller&&b.connected===true?",offer=NULL,answer=NULL":""
  const row=await one("UPDATE bhshai.voice_calls SET "+self+"=$1,expires=LEAST("+other+",$1::bigint)+$2::bigint"+clear+
    " WHERE id=$3 AND expires>$1 RETURNING "+(caller?"answer":"offer")+" AS remote,media,media_key",now,lease,b.id)
  if(!row)return unavailable()
  if(row.media==="upgrade")return json({state:"upgrade"})
  if(row.media==="relay"){
    check(publicKey&&row.media_key,"Call service unavailable.",503)
    return json({state:"accepted",media:"relay",secret:row.media_key,key:publicKey})
  }
  return json({state:"accepted",media:row.media,remote:b.connected===true?"":row.remote||""})
}
