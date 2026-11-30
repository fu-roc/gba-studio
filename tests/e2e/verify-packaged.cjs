const { spawn } = require('node:child_process');
const path = require('node:path');
const http = require('node:http');
const ROOT = 'C:/Users/furoc/Documents/ChatGPT/口袋妖怪/gba-studio';
const EXE = path.join(ROOT, 'release2/win-unpacked/GBA Studio.exe');
const PORT = 9248;
const get = u => new Promise((res,rej)=>http.get(u,r=>{let b='';r.on('data',c=>b+=c);r.on('end',()=>res(b));}).on('error',rej));
const wait = ms => new Promise(r=>setTimeout(r,ms));
(async()=>{
  const env={...process.env}; delete env.ELECTRON_RUN_AS_NODE; delete env.NODE_OPTIONS;
  const child=spawn(EXE,['--remote-debugging-port='+PORT],{cwd:path.dirname(EXE),env,stdio:'ignore'});
  let ok=false;
  try{
    let targets;
    for(let i=0;i<50;i++){await wait(500);try{targets=JSON.parse(await get('http://127.0.0.1:'+PORT+'/json'));if(targets.some(t=>t.type==='page'&&t.url.includes('index.html')))break;}catch{}}
    const page=targets.find(t=>t.type==='page'&&t.url.includes('index.html'));
    if(!page) throw new Error('无页面');
    const WS=require(path.join(ROOT,'node_modules/ws'));
    const ws=new WS(page.webSocketDebuggerUrl); let id=0; const p=new Map();
    ws.on('message',r=>{const m=JSON.parse(r);if(m.id&&p.has(m.id)){p.get(m.id)(m);p.delete(m.id);}});
    await new Promise(r=>ws.on('open',r));
    const cmd=(method,params={})=>new Promise(res=>{const i=++id;p.set(i,res);ws.send(JSON.stringify({id:i,method,params}));});
    const ev=async e=>(await cmd('Runtime.evaluate',{expression:e,awaitPromise:true,returnByValue:true})).result?.result?.value;
    console.log('打包版 API 注入:', await ev('!!window.api'));
    console.log('打包版 界面:', await ev('!!document.querySelector(".titlebar")'));
    // 跳过引导后加载 ROM
    await ev('document.querySelector("[data-testid=onboard-skip]")?.click()');
    await wait(500);
    const ROM='C:/Users/furoc/Documents/ChatGPT/口袋妖怪/口袋妖怪 - 绿宝石[漫游+TGB+口袋群星SP+小电](2024官译修正)(简)(US)(128Mb).gba';
    await ev(`window.api.openPath(${JSON.stringify(ROM)}).then(r=>window.__r=r)`);
    for(let i=0;i<40;i++){await wait(300);if(await ev('!!window.__r'))break;}
    const openR=await ev('window.__r');
    await wait(1200);
    const fc=await ev('Number(document.querySelector("[data-testid=frame-count]")?.textContent||0)');
    console.log('打包版 ROM 加载:', openR&&openR.ok, openR?.error);
    console.log('打包版 帧渲染:', fc);
    ok=!!(openR&&openR.ok)&&fc>5;
    console.log(ok?'PASS  打包版实测可运行':'FAIL  打包版异常');
    ws.close();
  }catch(e){console.error('异常:',e.message);}
  finally{child.kill();}
  process.exit(ok?0:1);
})();
