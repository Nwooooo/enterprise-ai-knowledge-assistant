
const base = import.meta.env.VITE_API_BASE ?? ''
export interface User { token:string; username:string; role:string; department:string; displayName:string }
export const store = {
  get user(): User|null { const s=localStorage.getItem('kb-user'); return s?JSON.parse(s):null },
  set user(u:User|null){ u?localStorage.setItem('kb-user',JSON.stringify(u)):localStorage.removeItem('kb-user') }
}
export async function api<T>(path:string, init:RequestInit={}):Promise<T>{
  const headers:Record<string,string>={'Content-Type':'application/json',...(init.headers as any)}
  if(store.user) headers.Authorization=`Bearer ${store.user.token}`
  const r=await fetch(base+path,{...init,headers})
  if(!r.ok) throw new Error((await r.text())||r.statusText)
  return r.json()
}
export async function upload(path:string, form:FormData){
  const r=await fetch(base+path,{method:'POST',body:form,
    headers: store.user?{Authorization:`Bearer ${store.user.token}`}:{}})
  if(!r.ok) throw new Error(await r.text())
  return r.json()
}
