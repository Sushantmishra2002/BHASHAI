// Deletion and notification are one statement, so concurrent polls produce one event.
export const expireCalls=(run,now)=>run(
  "WITH ended AS (DELETE FROM bhshai.voice_calls WHERE expires<=$1 RETURNING caller,callee,answering,expires) "+
  "INSERT INTO bhshai.notifications(owner,peer,kind,sent) SELECT callee,caller,'missed',expires FROM ended WHERE answering IS NULL",now)

export async function notifications({path,m,b,owner,q,now,check,rows,one,run,json}){
 if(path==="notifications"&&m==="GET"){
   await expireCalls(run,now)
   const visible=" FROM bhshai.notifications n JOIN bhshai.accounts a ON a.id=n.peer WHERE n.owner=$1 AND NOT EXISTS "+
    "(SELECT 1 FROM bhshai.blocks x WHERE (x.owner=n.owner AND x.peer=n.peer) OR (x.owner=n.peer AND x.peer=n.owner))"
   if(q.get("count")==="1")return json(await one("SELECT count(*)::int AS unread"+visible+" AND NOT n.seen",owner))
   const items=await rows('SELECT n.seq,n.sent,n.peer,n.kind,n.seen AS "read",a.username'+visible+" ORDER BY n.seq DESC LIMIT 100",owner)
   return json({items,unread:items.filter(x=>!x.read).length})
 }
 check(path==="notifications/read"&&m==="POST","Unknown operation",404)
 const n=b.through??b.seq
 check(Number.isSafeInteger(n)&&n>0)
 await run("UPDATE bhshai.notifications SET seen=true WHERE owner=$1 AND NOT seen AND seq"+(b.through?"<=":"=")+"$2",owner,n)
 return json({})
}
