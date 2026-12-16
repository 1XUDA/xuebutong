
// 每次只保留当前题目的任务和答案，切题、翻页或取消时废弃异步结果。
let active=null;
function resetSearch(){
 const old=active;active=null;
 if(old){old.abort.abort();clearInterval(old.timer);clearTimeout(old.waitTimer);old.cleanup?.();}
 clearHint();
 answerBox.hidden=true;answerBox.replaceChildren();
 capture.hidden=true;capture.replaceChildren();
}
function current(task){
 if(active!==task)return false;
 try{if(location.href===task.url&&task.valid())return true;}catch{}
 resetSearch();return false;
}
function begin(valid=()=>true){
 const task={url:location.href,abort:new AbortController(),valid,ready:false};
 active=task;task.timer=setInterval(()=>current(task),450);
 return task;
}
function applyAppearance(el,c){
 Object.assign(el.style,{fontSize:c.size+'px',color:c.color,backgroundColor:'rgba(28,25,31,'+c.background/100+')'});
}
function place(x,y){
 answerBox.style.left=clamp(x,0,Math.max(0,innerWidth-answerBox.offsetWidth))+'px';
 answerBox.style.top=clamp(y,0,Math.max(0,innerHeight-answerBox.offsetHeight))+'px';
}
function display(){
 answerBox.hidden=false;
 const p=storage.get('position',null);
 place(p?p[0]*innerWidth:(innerWidth-answerBox.offsetWidth)/2,p?p[1]*innerHeight:(innerHeight-answerBox.offsetHeight)*.46);
}
function reveal(task,q,answers,image){
 mount();answerBox.replaceChildren();applyAppearance(answerBox,config);
 task.ready=true;task.copy=answers.map(v=>v.answer).join('\n');
 const lines=[];
 const details=config.showHints;
 if(details&&config.showQuestion)lines.push(q.stem);
 for(const result of answers){
   if(details){
     const title=[config.showSource?result.source:'',config.showModel?result.model:''].filter(Boolean).join(' · ');
     if(title)lines.push(title);
   }
   lines.push(result.answer);
   if(details&&config.showReason&&result.reason)lines.push(result.reason);
 }
 answerBox.textContent=lines.join('\n');
 if(details&&config.tools){
   const bar=document.createElement('div');bar.className='ans-tools';
   for(const [name,fn] of [['设置',()=>openSettings(4)],['复制',copyAnswer],['收起',()=>answerBox.hidden=true]]){
     if(name==='复制'&&!config.copy)continue;
     const b=document.createElement('button');b.textContent=name;b.onclick=fn;bar.append(b);
   }
   answerBox.append(bar);
 }
 display();answerBox.scrollTop=0;
 if(!image&&config.history){
   const rows=storage.get('history',[]);
   rows.unshift({q:questionText(q).slice(0,1500),answer:task.copy.slice(0,2000),time:Date.now()});
   storage.set('history',rows.slice(0,50));
 }
}
function copyAnswer(){
 if(!config.copy||!active?.ready)return;
 try{GM_setClipboard(active.copy,'text');notify('已复制答案',1200);}
 catch{notify('复制失败，请检查脚本猫权限。');}
}
let drag;
answerBox.onpointerdown=e=>{
 if(e.button!==0||e.target.closest('button')||answerBox.scrollHeight>answerBox.clientHeight&&e.offsetX>=answerBox.clientWidth)return;
 const r=answerBox.getBoundingClientRect();drag={x:e.clientX,y:e.clientY,left:r.left,top:r.top,changed:false};
 answerBox.setPointerCapture(e.pointerId);
};
answerBox.onpointermove=e=>{
 if(!drag)return;
 const dx=e.clientX-drag.x,dy=e.clientY-drag.y;
 if(Math.hypot(dx,dy)>4)drag.changed=true;
 if(drag.changed)place(drag.left+dx,drag.top+dy);
};
answerBox.onpointerup=()=>{
 if(!drag)return;
 if(drag.changed)storage.set('position',[answerBox.offsetLeft/innerWidth,answerBox.offsetTop/innerHeight]);
 else if(config.copy)copyAnswer();
 else answerBox.hidden=true;
 drag=null;
};
answerBox.onlostpointercapture=()=>drag=null;
window.addEventListener('resize',()=>{if(!answerBox.hidden)display();});
window.addEventListener('pagehide',resetSearch);
document.addEventListener('visibilitychange',()=>{if(document.hidden&&active&&!active.sharing)resetSearch();});
async function answerTask(task,q,image=null){
 // 本地命中和快速回复不闪烁。换题或取消时同时清理延时提示。
 if(config.showHints)task.waitTimer=setTimeout(()=>{
   if(current(task)&&!task.ready)notify('正在查询 · Esc 取消',0);
 },180);
 try{
   const {answers,partial}=await solve(q,image,task.abort.signal);
   if(!current(task))return;
   clearHint();
   reveal(task,q,answers,!!image);
   if(partial)notify('部分模型未返回答案，已显示其余结果。');
 }catch(e){
   if(active!==task)return;
   resetSearch();notify(e.message||'搜题失败，请重试。',4300);
 }finally{clearTimeout(task.waitTimer);}
}
function readAction(){
 resetSearch();config=loadConfig();
 if(!config.enabled)return notify('搜题已暂停，请在设置中启用。');
 try{const {q,valid}=readQuestion();answerTask(begin(valid),q);}
 catch(e){resetSearch();notify(e.message||'未能读取题目，请手动选中题目。');}
}
function flip(){
 if(active&&!current(active))return;
 if(active&&!active.ready)return;
 if(!active)return notify('暂无可显示的答案。');
 clearHint();
 if(answerBox.hidden)display();else answerBox.hidden=true;
}
// 共享只用于取一帧。立即停止共享，在本机框选、预览、确认后才发送选区。
async function captureAction(){
 resetSearch();config=loadConfig();
 if(!config.enabled)return notify('搜题已暂停，请在设置中启用。');
 if(config.mode==='offline'||demo)return notify('本地模式不发送截图。请配置识图模型并启用联网策略。',4500);
 const i=config.visionSource,p=profile(i);
 if(!p.key||!p.vision)return notify('请在模型设置中选择截图模型，并在搜题策略中指定供应商。');
 if(!navigator.mediaDevices?.getDisplayMedia)return notify('当前页面不允许共享，请在浏览器顶层页面重试。');
 const task=begin();task.sharing=true;
 let stream;
 try{
   stream=await navigator.mediaDevices.getDisplayMedia({video:true,audio:false,preferCurrentTab:true});
   const stop=()=>stream?.getTracks().forEach(t=>t.stop());task.cleanup=stop;
   if(!current(task))return;
   const video=document.createElement('video');video.muted=true;video.srcObject=stream;
   const frame=async()=>{
     await video.play();
     if(video.readyState<2&&video.requestVideoFrameCallback)await new Promise(r=>video.requestVideoFrameCallback(r));
   };
   await Promise.race([frame(),new Promise((_,reject)=>setTimeout(()=>reject(new Error('截图超时')),5000))]);
   if(!current(task))return;
   const canvas=document.createElement('canvas');
   const ratio=Math.min(1,4096/Math.max(video.videoWidth,video.videoHeight));
   canvas.width=Math.round(video.videoWidth*ratio);canvas.height=Math.round(video.videoHeight*ratio);
   canvas.getContext('2d').drawImage(video,0,0,canvas.width,canvas.height);
   stop();video.srcObject=null;task.sharing=false;
   if(!canvas.width||!canvas.height)fail('未取得截图。');
   const visible=[...document.querySelectorAll(blockSelector)].filter(n=>onScreen(n)&&drawn(n));
   const target=(pointer?document.elementFromPoint(pointer.x,pointer.y)?.closest(blockSelector):null)||(visible.length===1?visible[0]:null);
   if(target){
     const snapshot=target.innerText;
     task.valid=()=>target.isConnected&&drawn(target)&&onScreen(target)&&target.innerText===snapshot;
   }
   mount();capture.hidden=false;
   capture.innerHTML=`<div class="crop" hidden></div><div class="row"><p>拖动框选题目，仅发送框内图片至 ${esc(providers[i][0])}。</p><button id="cancel">取消</button><button id="send" disabled class="primary">发送选区</button></div>`;
   capture.prepend(canvas);
   const rect=$('.crop'),button=$('#send');
   let start=null,box=null;
   const pos=e=>{const r=canvas.getBoundingClientRect();return [clamp(e.clientX,r.left,r.right),clamp(e.clientY,r.top,r.bottom)];};
   canvas.onpointerdown=e=>{
     if(e.button!==0)return;
     canvas.setPointerCapture(e.pointerId);start=pos(e);box=null;button.disabled=true;rect.hidden=true;
   };
   canvas.onpointermove=e=>{
     if(!start)return;
     const [x,y]=pos(e),[sx,sy]=start;
     box=[Math.min(x,sx),Math.min(y,sy),Math.abs(x-sx),Math.abs(y-sy)];
     rect.hidden=false;
     ['left','top','width','height'].forEach((k,j)=>rect.style[k]=box[j]+'px');
   };
   canvas.onpointerup=e=>{
     if(!start)return;
     canvas.onpointermove(e);start=null;button.disabled=box[2]<12||box[3]<12;
   };
   $('#cancel').onclick=resetSearch;
   button.onclick=()=>{
     if(!current(task)||!box)return;
     const r=canvas.getBoundingClientRect(),kx=canvas.width/r.width,ky=canvas.height/r.height;
     const [x,y,w,h]=box,cut=document.createElement('canvas');
     cut.width=Math.round(w*kx);cut.height=Math.round(h*ky);
     cut.getContext('2d').drawImage(canvas,(x-r.left)*kx,(y-r.top)*ky,w*kx,h*ky,0,0,cut.width,cut.height);
     capture.hidden=true;capture.replaceChildren();
     answerTask(task,{stem:'框选截图',options:[],type:''},cut.toDataURL('image/jpeg',.94));
   };
 }catch(e){
   if(active===task){
     resetSearch();
     notify(e.name==='NotAllowedError'?'已取消或浏览器未授权屏幕共享。':'截图失败，请在浏览器顶层页面重试。');
   }
 }
 finally{stream?.getTracks().forEach(t=>t.stop());task.cleanup=null;task.sharing=false;}
}
document.addEventListener('keydown',e=>{
 if(!e.isTrusted||e.repeat||e.isComposing||e.metaKey)return;
 if(e.key==='Escape'&&(active||!veil.hidden||!toast.hidden)){
   if(!veil.hidden)closeSettings();else resetSearch();e.preventDefault();e.stopPropagation();return;
 }
 if(!veil.hidden||!capture.hidden||document.designMode==='on')return;
 const combo=keyName(e);if(!combo)return;
 const path=e.composedPath();
 if(path.some(n=>n?.isContentEditable||n?.matches?.(editable+', [role="combobox"],[role="spinbutton"]')))return;
 if(/^(Space|Arrow)/.test(e.code)&&path.some(n=>n?.matches?.('button,input,summary,[role="button"],[role="slider"],[role="listbox"],[role="menu"]')))return;
 config=loadConfig();
 const index=config.keys.indexOf(combo);
 if(index<0||!config.enabled&&index!==3)return;
 e.preventDefault();e.stopPropagation();
 [readAction,captureAction,flip,()=>openSettings()][index]();
},true);
if(window.top===window){
 GM_registerMenuCommand('学不通 · 设置',()=>openSettings());
 GM_registerMenuCommand('学不通 · 题库导入',()=>openSettings(2));
 GM_registerMenuCommand('学不通 · 网页搜题',readAction);
}
})();
