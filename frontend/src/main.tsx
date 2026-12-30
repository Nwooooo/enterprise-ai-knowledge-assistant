import React, { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { api, upload, store, User } from './api'
import './style.css'

interface Citation { chunkId:number; documentTitle:string; pageNo:number; score:number; snippet:string }
interface Answer { answer:string; refused:boolean; citations:Citation[]; topScore:number; latencyMs:number; costUsd:number; provider:string }
interface Kb { id:number; name:string; description:string; ownerDepartment:string }
interface Doc { id:number; title:string; fileName:string; version:number; status:string; chunkCount:number; visibleDepartments:string; errorMessage?:string }
interface Ticket { id:number; title:string; description:string; status:string; priority:string; category:string; requester:string; assignee?:string; aiSuggestion?:string; aiDraftReply?:string }

function App(){
  const [user,setUser]=useState<User|null>(store.user)
  const [tab,setTab]=useState<'qa'|'kb'|'tickets'|'admin'>('qa')
  if(!user) return <Login onLogin={u=>{store.user=u;setUser(u)}}/>
  return <div className="layout">
    <aside>
      <h1>AI 知识库<br/>与工单助手</h1>
      <p className="muted">{user.displayName} · {user.role} · {user.department}</p>
      {(['qa','kb','tickets','admin'] as const).map(t=>
        <button key={t} className={tab===t?'nav active':'nav'} onClick={()=>setTab(t)}>
          {{qa:'知识问答',kb:'知识库',tickets:'工单助手',admin:'运营与评估'}[t]}</button>)}
      <button className="nav" onClick={()=>{store.user=null;setUser(null)}}>退出登录</button>
    </aside>
    <main>
      {tab==='qa'&&<Qa/>}{tab==='kb'&&<Knowledge/>}
      {tab==='tickets'&&<Tickets/>}{tab==='admin'&&<Admin/>}
    </main>
  </div>
}

function Login({onLogin}:{onLogin:(u:User)=>void}){
  const [username,setUsername]=useState('agent');const [password,setPassword]=useState('demo1234')
  const [err,setErr]=useState('')
  return <div className="login"><div className="card">
    <h1>企业 AI 知识库与工单助手</h1>
    <p className="muted">演示账号（密码均为 demo1234）：admin / manager / agent（客服）/ employee（销售）/ hr（人事）。
    不同部门看到的知识范围不同，可用来验证检索阶段权限过滤。</p>
    <input value={username} onChange={e=>setUsername(e.target.value)} placeholder="用户名"/>
    <input type="password" value={password} onChange={e=>setPassword(e.target.value)} placeholder="密码"/>
    {err&&<p className="err">{err}</p>}
    <button className="primary" onClick={async()=>{
      try{onLogin(await api<User>('/api/auth/login',{method:'POST',body:JSON.stringify({username,password})}))}
      catch{setErr('登录失败，请检查账号密码')}}}>登录</button>
  </div></div>
}

function Qa(){
  const [q,setQ]=useState('签收后几天内可以无理由退款？')
  const [ans,setAns]=useState<Answer|null>(null);const [busy,setBusy]=useState(false)
  const ask=async()=>{setBusy(true)
    try{setAns(await api<Answer>('/api/qa/ask',{method:'POST',body:JSON.stringify({question:q})}))}
    finally{setBusy(false)}}
  return <section><h2>知识问答</h2>
    <p className="muted">答案带引用来源；无足够依据时明确拒答。试试问「年假满5年有几天」——非人事部门检索不到。</p>
    <div className="row"><input className="grow" value={q} onChange={e=>setQ(e.target.value)}
      onKeyDown={e=>e.key==='Enter'&&ask()}/>
      <button className="primary" disabled={busy} onClick={ask}>{busy?'检索中…':'提问'}</button></div>
    {ans&&<div className="card">
      <span className={ans.refused?'badge warn':'badge ok'}>{ans.refused?'已拒答（无足够依据）':'已回答'}</span>
      <pre className="answer">{ans.answer}</pre>
      {ans.citations.map(c=><div key={c.chunkId} className="cite">
        <b>{c.documentTitle}</b> p.{c.pageNo} · 相似度 {c.score}<br/><span className="muted">{c.snippet}</span></div>)}
      <p className="muted">延迟 {ans.latencyMs}ms · 成本 ${ans.costUsd.toFixed(4)} · 模型 {ans.provider}</p>
    </div>}
  </section>
}

function Knowledge(){
  const [kbs,setKbs]=useState<Kb[]>([]);const [kbId,setKbId]=useState<number>(0)
  const [docs,setDocs]=useState<Doc[]>([]);const [title,setTitle]=useState('')
  const [depts,setDepts]=useState('');const [content,setContent]=useState('')
  const load=async()=>{const list=await api<Kb[]>('/api/kb');setKbs(list)
    if(list.length&&!kbId)setKbId(list[0].id)}
  useEffect(()=>{load()},[])
  useEffect(()=>{if(kbId)api<Doc[]>(`/api/kb/${kbId}/documents`).then(setDocs)},[kbId])
  const refresh=()=>api<Doc[]>(`/api/kb/${kbId}/documents`).then(setDocs)
  return <section><h2>知识库与文档</h2>
    <div className="row"><select value={kbId} onChange={e=>setKbId(+e.target.value)}>
      {kbs.map(k=><option key={k.id} value={k.id}>{k.name}（{k.ownerDepartment}）</option>)}</select>
      <button onClick={refresh}>刷新</button></div>
    <table><thead><tr><th>文档</th><th>版本</th><th>状态</th><th>分块</th><th>可见部门</th><th>操作</th></tr></thead>
    <tbody>{docs.map(d=><tr key={d.id}><td>{d.title}<br/><span className="muted">{d.fileName}</span></td>
      <td>v{d.version}</td><td>{d.status}{d.errorMessage?`（${d.errorMessage}）`:''}</td><td>{d.chunkCount}</td>
      <td>{d.visibleDepartments||'全部'}</td>
      <td><button onClick={async()=>{await api(`/api/kb/documents/${d.id}/reindex`,{method:'POST'});refresh()}}>重建索引</button>
      <button onClick={async()=>{await api(`/api/kb/documents/${d.id}`,{method:'DELETE'});refresh()}}>删除</button></td></tr>)}</tbody></table>
    <div className="card"><h3>新增文档（文本）</h3>
      <input placeholder="标题" value={title} onChange={e=>setTitle(e.target.value)}/>
      <input placeholder="可见部门，逗号分隔，留空=全部（如 HR,SALES）" value={depts} onChange={e=>setDepts(e.target.value)}/>
      <textarea rows={5} placeholder="文档内容（Markdown/纯文本）" value={content} onChange={e=>setContent(e.target.value)}/>
      <button className="primary" onClick={async()=>{
        await api('/api/kb/documents/text',{method:'POST',body:JSON.stringify(
          {kbId:String(kbId),title,content,visibleDepartments:depts})});refresh()}}>入库并索引</button>
      <h3>上传文件（PDF / Word / Markdown）</h3>
      <input type="file" onChange={async e=>{const f=e.target.files?.[0];if(!f)return
        const form=new FormData();form.append('title',f.name);form.append('file',f)
        form.append('visibleDepartments',depts)
        await upload(`/api/kb/${kbId}/documents`,form);setTimeout(refresh,800)}}/>
    </div>
  </section>
}

function Tickets(){
  const [list,setList]=useState<Ticket[]>([]);const [title,setTitle]=useState('')
  const [desc,setDesc]=useState('');const [sel,setSel]=useState<Ticket|null>(null)
  const load=()=>api<Ticket[]>('/api/tickets').then(setList)
  useEffect(()=>{load()},[])
  return <section><h2>工单助手</h2>
    <p className="muted">AI 只生成处理建议与回复草稿，发送与关单必须人工确认。</p>
    <div className="card"><input placeholder="工单标题" value={title} onChange={e=>setTitle(e.target.value)}/>
      <textarea rows={3} placeholder="问题描述" value={desc} onChange={e=>setDesc(e.target.value)}/>
      <button className="primary" onClick={async()=>{
        const t=await api<Ticket>('/api/tickets',{method:'POST',body:JSON.stringify({title,description:desc})})
        setSel(t);load()}}>创建工单并生成草稿</button></div>
    <table><thead><tr><th>#</th><th>标题</th><th>状态</th><th>优先级</th><th>提交人</th><th></th></tr></thead>
    <tbody>{list.map(t=><tr key={t.id}><td>{t.id}</td><td>{t.title}</td><td>{t.status}</td>
      <td>{t.priority}</td><td>{t.requester}</td>
      <td><button onClick={()=>setSel(t)}>查看草稿</button></td></tr>)}</tbody></table>
    {sel&&<div className="card"><h3>{sel.title}</h3><p>{sel.description}</p>
      <h4>AI 处理建议</h4><pre className="answer">{sel.aiSuggestion||'（未生成）'}</pre>
      <h4>回复草稿（人工确认后发送）</h4><pre className="answer">{sel.aiDraftReply||'（未生成）'}</pre>
      <div className="row">
        {['IN_PROGRESS','WAITING','RESOLVED','CLOSED'].map(s=>
          <button key={s} onClick={async()=>{try{
            setSel(await api<Ticket>(`/api/tickets/${sel.id}/transition`,
              {method:'POST',body:JSON.stringify({status:s})}));load()}
            catch(e){alert('状态流转不合法')}}}>{s}</button>)}
      </div></div>}
  </section>
}

function Admin(){
  const [stats,setStats]=useState<any>(null);const [runs,setRuns]=useState<any[]>([])
  const [logs,setLogs]=useState<any[]>([])
  const load=async()=>{try{setStats(await api('/api/admin/stats'))
    setRuns(await api('/api/admin/eval/runs'));setLogs(await api('/api/admin/qa-logs'))}
    catch{setStats({error:'需要 ADMIN 或 MANAGER 角色'})}}
  useEffect(()=>{load()},[])
  if(!stats)return <section><h2>运营与评估</h2><p>加载中…</p></section>
  if(stats.error)return <section><h2>运营与评估</h2><p className="err">{stats.error}</p></section>
  return <section><h2>运营与评估</h2>
    <div className="grid">
      <div className="card stat"><b>{stats.totalQuestions}</b><span>总提问</span></div>
      <div className="card stat"><b>{(stats.refusalRate*100).toFixed(1)}%</b><span>拒答率</span></div>
      <div className="card stat"><b>{stats.avgLatencyMs.toFixed(0)}ms</b><span>平均延迟</span></div>
      <div className="card stat"><b>${stats.monthCostUsd.toFixed(4)}</b><span>近30天模型成本</span></div>
      <div className="card stat"><b>{stats.helpful}/{stats.unhelpful}</b><span>有帮助/没帮助</span></div>
    </div>
    <button className="primary" onClick={async()=>{
      await api('/api/admin/eval/run',{method:'POST'});load()}}>运行 30 条固定评估集</button>
    <table><thead><tr><th>时间</th><th>引用命中率</th><th>拒答准确率</th><th>平均延迟</th><th>成本</th></tr></thead>
    <tbody>{runs.map(r=><tr key={r.id}><td>{String(r.createdAt).replace('T',' ').slice(0,19)}</td>
      <td>{(r.citationHitRate*100).toFixed(1)}%（{r.citationHits}）</td>
      <td>{(r.refusalAccuracy*100).toFixed(1)}%（{r.correctRefusals}）</td>
      <td>{r.avgLatencyMs.toFixed(0)}ms</td><td>${r.totalCostUsd.toFixed(4)}</td></tr>)}</tbody></table>
    <h3>最近问答日志</h3>
    <table><thead><tr><th>用户</th><th>问题</th><th>拒答</th><th>最高相似度</th><th>延迟</th></tr></thead>
    <tbody>{logs.slice(0,15).map(l=><tr key={l.id}><td>{l.username}（{l.department}）</td>
      <td>{l.question}</td><td>{l.refused?'是':'否'}</td><td>{l.topScore?.toFixed(3)}</td>
      <td>{l.latencyMs}ms</td></tr>)}</tbody></table>
  </section>
}

createRoot(document.getElementById('root')!).render(<React.StrictMode><App/></React.StrictMode>)
