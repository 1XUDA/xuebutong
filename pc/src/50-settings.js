
// 弹层使用独立的样式和事件范围，不向网页暴露脚本 API。
const host=document.createElement('div');
const root=host.attachShadow({mode:'closed'});
const $=sel=>root.querySelector(sel);
const $$=sel=>Array.from(root.querySelectorAll(sel));
const book='<img src="ENCODED_APP_ICON" width="42" height="42" alt="">';
const tabs=[
 ['使用概览','M3 10 12 3l9 7v11h-7v-7h-4v7H3Z'],
 ['模型与 API','M4 6h16v12H4ZM8 10v4m8-4v4M12 6V2M1 10v4m22-4v4'],
 ['本地题库','M3 4q5-1 9 2 4-3 9-2v15q-5-1-9 2-4-3-9-2ZM12 6v15'],
 ['搜题策略','M3 7h4m5 0h9M3 17h9m5 0h4M7 5h5v4H7Zm5 10h5v4h-5Z'],
 ['答案显示','M2 4h20v14H2ZM7 21h10M12 18v3M8 8h8m-4 0v6'],
 ['快捷键','M2 5h20v14H2ZM6 10h.5m3 0h.5m4 0h.5m3 0h.5M8 14h8'],
 ['搜题历史','M4 7a9 9 0 1 1-1 8M4 2v6h6m2-1v6l4 2']
];
const keyNames=['读取网页题目','框选截图','显示或收起答案','打开设置'];
const icon=i=>`<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${tabs[i][1]}"/></svg>`;
const css=/*CSS*/'';
root.innerHTML=`<style>${css}</style><div class="frame">
 <div class="answer" role="status" hidden></div>
 <div class="veil" hidden><section class="shell" aria-label="学不通设置" role="dialog" aria-modal="true">
  <div class="head"><div class="brand">${book}学不通 PC <span class="tag">${demo?'离线体验':version}</span></div><div class="row"><span class="pill" id="status"></span><button class="close" aria-label="关闭设置">×</button></div></div>
  <div class="body"><div class="nav">${tabs.map(([name],i)=>`<button data-tab="${i}">${icon(i)}${name}</button>`).join('')}</div><div class="pane"></div></div>
  <div class="foot"><p id="feedback" role="status"></p><button class="primary" id="save">保存设置</button></div>
 </section></div>
 <div class="capture" hidden></div>
 <div class="toast" role="status" hidden></div>
</div>`;
function mount(){if(!host.isConnected)document.documentElement.appendChild(host);}
const veil=$('.veil'),pane=$('.pane'),answerBox=$('.answer'),capture=$('.capture');
const toast=$('.toast');
let hintTimer;
function clearHint(){
 clearTimeout(hintTimer);toast.hidden=true;toast.textContent='';
}
// 网页提示统一受开关控制，设置页内的校验信息独立保留。
function notify(message,ms=3200){
 clearHint();
 if(!config.showHints||!veil.hidden||!message)return;
 mount();toast.textContent=message;toast.hidden=false;
 if(ms)hintTimer=setTimeout(clearHint,ms);
}
function feedback(s='',error=false){
 const bar=$('#feedback');bar.textContent=s;bar.classList.toggle('error',error);
}
let draft,models,currentTab=0,providerIndex=0,preview,discoveryTimer,profileGeneration=0;
const checked=b=>b?' checked':'';
const toggle=(k,text)=>`<label class="switch"><input type="checkbox" data-toggle="${k}"${checked(draft[k])}>${text}</label>`;
const modes=['仅本地题库','优先查库，未命中再问模型','直接使用模型'];
const modeId=['offline','first','online'];
const selectOptions=(data,index)=>data.map((v,k)=>`<option value="${k}"${k===index?' selected':''}>${esc(v)}</option>`).join('');
const picker=(title,id,choices,active)=>`<label class="field">${title}<select id="${id}">${selectOptions(choices,active)}</select></label>`;
const providerNames=providers.map(p=>p[0]);
const heading=(title,s)=>`<h1>${title}</h1><p>${s}</p>`;
function openSettings(i=0){
 if(!veil.hidden){closeSettings();return;}
 resetSearch();mount();
 config=loadConfig();draft={...config,keys:[...config.keys],compare:[...config.compare]};
 providerIndex=draft.primary;models=providers.map((p,j)=>profile(j));
 preview=null;veil.hidden=false;renderTab(i);$('.close').focus({preventScroll:true});
}
function closeSettings(){
 clearTimeout(discoveryTimer);profileGeneration++;root.activeElement?.blur();veil.hidden=true;pane.replaceChildren();preview=null;draft=null;models=null;
}
function renderTab(i){
 clearTimeout(discoveryTimer);profileGeneration++;currentTab=i;
 feedback('设置修改后请点「保存设置」');
 $$('.nav button').forEach((b,k)=>{b.classList.toggle('on',k===i);b.setAttribute('aria-pressed',String(k===i));});
 $('#status').textContent=draft.enabled?modes[modeId.indexOf(draft.mode)]:'已暂停';
 pane.scrollTop=0;
 [overview,modelPage,bankPage,strategy,appearance,keyPage,historyPage][i]();
 $$('[data-toggle]').forEach(b=>b.onchange=()=>{draft[b.dataset.toggle]=b.checked;});
}
function overview(){
 const count=bank().length;
 const shortcut=draft.keys[0];
 const keyGraphic=shortcut==='Alt+Q'?
   '<rect x="15" y="26" width="46" height="40" rx="8"/><rect x="67" y="26" width="30" height="40" rx="8"/><g fill="#b52935" font-size="17"><text x="25" y="52">Alt</text><text x="75" y="52">Q</text></g>':
   `<rect x="15" y="26" width="82" height="40" rx="8"/><text x="56" y="52" text-anchor="middle" font-size="${Math.min(22,Math.floor(95/shortcut.length))}" fill="#b52935">${esc(shortcut)}</text>`;
 const title=!draft.enabled?'搜题已暂停':count||draft.mode!=='offline'?'打开练习题，按下快捷键':'先导入题库或配置模型';
 pane.innerHTML=`<div class="callout"><div><h1>${title}</h1><p>在普通网页上指向一道题，或选中题干和全部选项。</p></div>
 <svg viewBox="0 0 120 96" aria-hidden="true"><g transform="rotate(-10 60 48)"><rect x="9" y="26" width="95" height="56" rx="12" fill="#c22b3e"/><rect x="9" y="19" width="95" height="56" rx="12" fill="#fb5550"/>
 <g fill="#fff4e9" font-weight="750">${keyGraphic}</g></g><path d="M98 0Q100 15 115 15Q100 17 98 31Q96 17 81 15Q96 14 98 0" fill="#fba645"/></svg></div>
 <div class="grid"><button class="stat" data-go="2"><div><b>本地题库</b><p>${count.toLocaleString()} 道题 · Excel 导入</p></div>→</button>
 <button class="stat" data-go="1"><div><b>模型与 API</b><p>${models.filter(p=>p.key).length} 个供应商已配置</p></div>→</button></div>
 <div class="row between">${toggle('enabled','启用搜题快捷键')}<button data-go="3">调整搜题策略</button></div>
 <h2>操作快捷键</h2>${keyNames.map((n,i)=>`<div class="line">${n}<kbd>${esc(draft.keys[i])}</kbd></div>`).join('')}
 <div class="box"><p>${demo?'本页仅使用示例数据，关闭刷新后恢复初始状态。在线模型功能请安装脚本猫脚本后使用。':'按需读取当前一道练习题。请避开个人信息，并遵守课程规则。'}</p></div>`;
 $$('[data-go]').forEach(b=>b.onclick=()=>renderTab(+b.dataset.go));
}
function modelPage(){
 const i=providerIndex,m=models[i],gen=profileGeneration;
 pane.innerHTML=heading('模型与 API','选择供应商，输入自己的 Key。获取列表只联系所选供应商。')+
 picker('供应商','provider',providerNames,i)+
 `<p>${providers[i][1]}</p>
 <label class="field">API Key<input id="api" type="password" autocomplete="off" placeholder="${m.key?'已保存，留空保持不变':'粘贴 Key 后自动获取模型列表'}" spellcheck="false"></label>
 <div class="row"><button id="fetch">获取模型列表</button><button id="removeKey">清除 Key</button><span id="total" class="muted"></span></div>
 <div class="grid">${[['text','文字模型'],['vision','截图模型']].map(([k,t])=>`<label class="field">${t}<input id="${k}" autocomplete="off" list="models" placeholder="选择或填写模型 ID" value="${esc(m[k])}"><select aria-label="选择${t}" id="pick-${k}"></select></label>`).join('')}</div>
 <datalist id="models"></datalist>
 <div class="row between"><small id="capability"></small><button id="test">验证识图</button></div>
 <div class="notice">验证识图会发送一张随机数字测试图，可能计费。Key 保存在脚本猫的脚本存储中。请仅在可信设备使用。</div>
 <button id="use">设为主模型并启用优先查库</button>`;
 const capability=()=>$('#capability').textContent=m.verified&&m.verified===m.vision?'已通过测试图验证':visionHint(m.vision);
 function update(){
   const list=m.models.map(s=>`<option value="${esc(s)}">${esc(s)}</option>`).join('');
   $('#models').innerHTML=list;
   $('#total').textContent=m.models.length?'共 '+m.models.length+' 个模型':'可手动填写 ID';
   for(const field of ['text','vision']){
     const selector=$('#pick-'+field);
     selector.innerHTML='<option value="">从列表选择…</option>'+list;
     selector.value=m.models.includes(m[field])?m[field]:'';
     selector.onchange=()=>{if(selector.value){m[field]=$('#'+field).value=selector.value;capability();}};
     $('#'+field).oninput=e=>{m[field]=e.target.value.trim();selector.value=m.models.includes(m[field])?m[field]:'';capability();};
   }
   capability();
 }
 update();
 $('#provider').onchange=e=>{providerIndex=+e.target.value;renderTab(1);};
 let serial=0;
 async function fetchModels(){
   clearTimeout(discoveryTimer);
   const key=m.key,id=++serial;
   feedback('正在获取可用模型…');
   try{
     const ids=await discover(i,key);
     if(id!==serial||m.key!==key)return;
     m.models=ids;
     if(!ids.includes(m.text))m.text=ids.find(s=>!/(embedding|rerank|moderation|tts|whisper|image|video|audio)/i.test(s))||'';
     if(gen===profileGeneration){$('#text').value=m.text;update();feedback('列表已更新，请确认所选模型。');}
   }catch(e){if(gen===profileGeneration&&id===serial)feedback(e.message,true);}
 }
 if(demo){$('#api').disabled=true;$('#api').placeholder='离线体验不接收 Key';}
 const original=m.key;
 $('#api').oninput=e=>{
   clearTimeout(discoveryTimer);serial++;
   const key=e.target.value.trim();
   m.key=key||original;m.models=[];m.verified='';update();
   if(key.length>=8&&!/\s/.test(key))discoveryTimer=setTimeout(fetchModels,850);
 };
 $('#removeKey').onclick=()=>{m.key='';m.verified='';m.models=[];renderTab(1);feedback('点保存设置后清除当前 Key。');};
 $('#fetch').onclick=fetchModels;
 $('#test').onclick=async e=>{
   const key=m.key,id=m.vision,btn=e.currentTarget;
   if(!id)return feedback('请选择截图模型。',true);
   btn.disabled=true;feedback('正在验证识图…');
   try{await probe(i,key,id);if(gen===profileGeneration&&key===m.key&&id===m.vision){m.verified=id;capability();feedback('验证通过，保存后生效。');}}
   catch(err){if(gen===profileGeneration){m.verified='';capability();feedback(err.message,true);}}
   finally{btn.disabled=false;}
 };
 $('#use').onclick=()=>{
   if(!m.key||!m.text)return feedback('请先填写 Key 和文字模型。',true);
   draft.primary=i;draft.mode='first';draft.compare=draft.compare.filter(id=>id!==i);if(m.vision)draft.visionSource=i;
   renderTab(3);
 };
}
function strategy(){
 pane.innerHTML=heading('搜题策略','本地匹配会核对题干和全部选项，选项换序后按内容重新计算答案。')+
 picker('作答方式','mode',modes,modeId.indexOf(draft.mode))+
 `<div class="grid">${picker('主模型供应商','primary',providerNames,draft.primary)}${picker('截图模型供应商','visionSource',providerNames,draft.visionSource)}</div>
 <h2>并行对比</h2><p>额外勾选的文字模型也会收到题面并可能分别计费。最多额外选择两个。</p>
 <div class="grid">${models.map((p,i)=>p.key&&p.text&&i!==draft.primary?`<label class="switch"><input type="checkbox" data-compare="${i}"${checked(draft.compare.includes(i))}>${providers[i][0]}</label>`:'').join('')||'<p>配置第二个供应商后可选。</p>'}</div>
 <label class="field">补充提示词<textarea rows="2" id="prompt" maxlength="1000" placeholder="例如：用中文解答，保留单位">${esc(draft.prompt)}</textarea></label>
 <div class="notice">联网时会向所选模型发送当前题目。框选截图需手动确认后发送，直接请求截图模型。仅本地模式不会发题。</div>`;
 $('#mode').onchange=e=>{draft.mode=modeId[+e.target.value];renderTab(3);};
 $('#primary').onchange=e=>{draft.primary=+e.target.value;draft.compare=draft.compare.filter(i=>i!==draft.primary);renderTab(3);};
 $('#visionSource').onchange=e=>draft.visionSource=+e.target.value;
 $('#prompt').oninput=e=>draft.prompt=e.target.value;
 $$('[data-compare]').forEach(b=>b.onchange=()=>{
   if(b.checked&&draft.compare.length>=2){b.checked=false;return feedback('最多同时对比三个模型。',true);}
   draft.compare=$$('[data-compare]:checked').map(b=>+b.dataset.compare);
 });
}
