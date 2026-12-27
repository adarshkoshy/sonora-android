import { useEffect, useState, type FormEvent } from "react";
import { useSonoraAuth } from "./auth";
import "./styles.css";
type Health = { status: string; service: string; apiVersion: string };
const apiBase = import.meta.env.VITE_SONORA_API_URL ?? "http://localhost:3000";
const dateLabel = (value: string | null) => value ? new Date(value).toLocaleString() : "Not yet seen";

export default function App() {
 const {user,devices,loading,error,login,register,refreshDevices,registerDevice,revokeDevice,logout}=useSonoraAuth();
 const [health,setHealth]=useState<Health|null>(null),[apiError,setApiError]=useState<string|null>(null);
 const [mode,setMode]=useState<"login"|"register">("login"),[email,setEmail]=useState(""),[password,setPassword]=useState(""),[displayName,setDisplayName]=useState("");
 const [deviceName,setDeviceName]=useState(()=>`Web · ${navigator.platform||"Browser"}`),[notice,setNotice]=useState<string|null>(null);
 useEffect(()=>{const c=new AbortController();fetch(`${apiBase.replace(/\/$/,"")}/api/v1/health`,{signal:c.signal}).then(async r=>{if(!r.ok)throw new Error(`API returned HTTP ${r.status}`);return await r.json() as Health}).then(setHealth).catch((e:unknown)=>{if(e instanceof DOMException&&e.name==="AbortError")return;setApiError(e instanceof Error?e.message:"Unable to reach API")});return()=>c.abort()},[]);
 useEffect(()=>{if(user)void refreshDevices().catch(()=>undefined)},[user,refreshDevices]);
 async function submit(e:FormEvent){e.preventDefault();setNotice(null);try{if(mode==="login")await login(email.trim(),password);else await register(email.trim(),password,displayName.trim()||undefined);setPassword("");setNotice(mode==="login"?"You're signed in.":"Your Sonora account is ready.")}catch{}}
 async function add(){try{await registerDevice(deviceName.trim());setNotice("This browser is now registered.")}catch{}}
 async function revoke(id:string){try{await revokeDevice(id);setNotice("Device access revoked.")}catch{}}
 async function signOut(){try{await logout();setNotice("Signed out. The local session token was cleared.")}catch{}}
 return <div className="shell"><header className="topbar"><a className="brand" href="/"><span className="brand-mark">S</span>sonora</a><span className="topbar-label">WEB COMPANION</span></header><main className="content">
 <section className="intro"><div className="eyebrow">YOUR MUSIC, CONNECTED</div><h1>One account.<br/><span>Every device.</span></h1><p>Manage your Sonora account and the devices connected to it.</p></section>
 <section className="service-strip" aria-live="polite"><i className={health?"status-dot online":"status-dot"}/>{health?`API online · ${health.service} ${health.apiVersion}`:apiError?"API unavailable":"Checking API connection…"}{apiError&&<small>{apiError}</small>}</section>
 {user?<section className="panel"><div className="panel-heading"><div><div className="eyebrow">ACCOUNT</div><h2>Welcome back.</h2></div><button className="button quiet" onClick={()=>void signOut()} disabled={loading}>Sign out</button></div>
 <div className="profile"><div className="avatar">{(user.displayName||user.email).slice(0,1).toUpperCase()}</div><div className="profile-copy"><strong>{user.displayName||"Sonora listener"}</strong><span>{user.email}</span></div><b className="account-pill">SIGNED IN</b></div><div className="divider"/>
 <div className="panel-heading"><div><div className="eyebrow">CONNECTED DEVICES</div><h2>Your devices <em>{devices.length}</em></h2></div><button className="button quiet" onClick={()=>void refreshDevices().catch(()=>undefined)} disabled={loading}>Refresh</button></div>
 <div className="device-add"><input aria-label="Device name" value={deviceName} onChange={e=>setDeviceName(e.target.value)} maxLength={80}/><button className="button primary" onClick={()=>void add()} disabled={loading||!deviceName.trim()}>Add this browser</button></div>
 <div>{devices.length===0?<div className="empty">No devices registered yet. Add this browser to get started.</div>:devices.map(d=><article className="device-row" key={d.id}><div className="device-icon">{d.platform==="android"?"▣":d.platform==="web"?"⌘":"▱"}</div><div className="device-copy"><strong>{d.name}</strong><span>{d.platform.toUpperCase()} · Last active {dateLabel(d.lastSeenAt)}</span></div><button className="revoke" onClick={()=>void revoke(d.id)} disabled={loading}>Revoke</button></article>)}</div>
 <p className="fine">Revoking a device removes its account access. It does not delete music stored locally on that device.</p></section>
 :<section className="panel"><div className="tabs"><button className={mode==="login"?"tab active":"tab"} onClick={()=>{setMode("login");setNotice(null)}}>Sign in</button><button className={mode==="register"?"tab active":"tab"} onClick={()=>{setMode("register");setNotice(null)}}>Create account</button></div>
 <div className="auth-copy"><div className="eyebrow">{mode==="login"?"GOOD TO HAVE YOU BACK":"GET STARTED WITH SONORA"}</div><h2>{mode==="login"?"Sign in to Sonora":"Create your account"}</h2><p>{mode==="login"?"Pick up where your music left off.":"One account to connect your Sonora devices."}</p></div>
 <form onSubmit={submit}>{mode==="register"&&<label>Display name<input value={displayName} onChange={e=>setDisplayName(e.target.value)} autoComplete="nickname" maxLength={80} placeholder="What should we call you?"/></label>}<label>Email address<input type="email" value={email} onChange={e=>setEmail(e.target.value)} autoComplete="email" required placeholder="you@example.com"/></label><label>Password<input type="password" value={password} onChange={e=>setPassword(e.target.value)} autoComplete={mode==="login"?"current-password":"new-password"} minLength={10} required placeholder="At least 10 characters"/></label><button className="button primary submit" disabled={loading||!email.trim()||password.length<10}>{loading?"Please wait…":mode==="login"?"Sign in":"Create account"} <span>↗</span></button></form>
 <p className="fine">Your session stays in memory in this browser. Signing out or reloading clears the local session token.</p></section>}
 {(error||notice)&&<div className={error?"feedback error":"feedback"} role="status">{error||notice}</div>}<footer><span>SONORA · WEB COMPANION</span><span>Local playback stays yours.</span></footer></main></div>
}
