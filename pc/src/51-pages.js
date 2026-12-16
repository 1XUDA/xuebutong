function bankPage(){
 const rows=bank();
 pane.innerHTML=heading('本地题库 · '+rows.length+' 题','支持手机端 7.0 的 12 列 Excel 模板和旧版 8 列模板。只读取首张表，导入前先预览。')+
 `<div class="row" style="margin:16px 0"><input id="file" type="file" accept=".xlsx" hidden><button id="import" class="primary">导入 Excel</button><button id="template">空白模板</button><button id="export">导出题库</button><button id="clear" class="warn">清空</button></div>
 <div id="preview"></div><input id="filter" placeholder="搜索题干或答案" aria-label="搜索题库"><div id="list"></div>`;
 $('#template').onclick=()=>exportBook([],'学不通题库模板');
 $('#export').onclick=()=>exportBook(rows,'学不通题库');
 $('#clear').onclick=()=>{
   if(confirm('确认清空本机题库？建议先导出备份。')){storage.set('bank',[]);preview=null;renderTab(2);feedback('题库已清空。');}
 };
 $('#import').onclick=()=>$('#file').click();
 $('#file').onchange=async e=>{
   const file=e.target.files[0],gen=profileGeneration;if(!file)return;
   e.target.value='';feedback('正在读取工作簿…');
   preview=null;$('#preview').replaceChildren();
   try{
     const table=await workbook(file);
     if(gen!==profileGeneration)return;
     preview=prepareRows(table);renderTab(2);feedback('请查看预览后确认导入。');
   }catch(error){if(gen===profileGeneration)feedback(error.message,true);}
 };
 if(preview){
   const {added,duplicate,errors}=preview;
   $('#preview').innerHTML=`<div class="box"><strong>可新增 ${added.length} 题　重复 ${duplicate} 题　异常 ${errors.length} 题</strong>
   ${added.slice(0,3).map(e=>`<p>${esc(e.stem.slice(0,65))} → ${esc(e.answer.slice(0,32))}</p>`).join('')}
   ${errors.slice(0,4).map(t=>`<p class="warn">${esc(t)}</p>`).join('')}
   <div class="row" style="margin-top:12px"><button id="commit" class="primary" ${added.length?'':'disabled'}>确认导入 ${added.length} 题</button><button id="skip">取消</button></div></div>`;
   $('#skip').onclick=()=>{preview=null;renderTab(2);};
   $('#commit').onclick=()=>{
     if(JSON.stringify(preview.initial)!==JSON.stringify(bank()))return feedback('其他标签已修改题库，请重新导入。',true);
     try{storage.set('bank',[...preview.initial,...added]);preview=null;renderTab(2);feedback('已导入 '+added.length+' 题。');}catch{feedback('保存失败，请检查脚本猫存储空间。',true);}
   };
 }
 const show=()=>{
   const f=norm($('#filter').value);
   const results=rows.filter(r=>norm(r.stem+r.answer).includes(f));
   $('#list').innerHTML=results.slice(0,40).map(r=>`<div class="line"><div><b>${esc(r.stem)}</b><p>${esc(r.type)}　${esc(r.answer)}</p></div><button data-remove="${rows.indexOf(r)}">删除</button></div>`).join('')+`<p style="margin-top:12px">${results.length?'共 '+results.length+' 题，最多显示前 40 条。':'没有找到题目。'}</p>`;
   $$('[data-remove]').forEach(b=>b.onclick=()=>{
     if(!confirm('从题库删除这一题？'))return;
     if(JSON.stringify(rows)!==JSON.stringify(bank()))return renderTab(2);
     storage.set('bank',rows.filter((_,i)=>i!==+b.dataset.remove));preview=null;renderTab(2);
   });
 };
 $('#filter').oninput=show;show();
}
function appearance(){
 pane.innerHTML=heading('答案显示','拖动答案可以调整位置，长答案可滚动查看。')+
 `<label class="hint-switch"><span><b>显示提示</b><small id="hintNote">显示查询进度、未命中和报错等消息。关闭后只显示答案。</small></span>
 <input type="checkbox" role="switch" aria-label="显示提示" aria-describedby="hintNote" data-toggle="showHints"${checked(draft.showHints)}></label>
 <div class="example"><div id="sample">AC</div></div>
 <div class="grid"><label>文字颜色<input id="color" type="color" value="${draft.color}"></label>
 <label>字号 <span id="sizeValue"></span><input id="size" type="range" min="14" max="58" value="${draft.size}"></label></div>
 <label>背景不透明度 <span id="bgValue"></span><input id="bg" type="range" min="0" max="100" value="${draft.background}"></label>
 <div class="grid">${[['showQuestion','显示题目'],['showReason','显示解析'],['showSource','显示来源'],['showModel','显示模型名称'],['tools','显示操作栏'],['copy','允许点击复制答案']].map(args=>toggle(...args)).join('')}</div>
 <div class="row"><button id="minimal">恢复默认</button><button id="classic">恢复旧版显示</button><button id="position">重置答案位置</button></div>`;
 const hints=$('[data-toggle="showHints"]');
 const syncDetails=()=>{
   $$('.grid [data-toggle]:not([data-toggle="copy"])').forEach(el=>{
     el.disabled=!hints.checked;
     el.closest('label').classList.toggle('inactive',el.disabled);
   });
 };
 hints.addEventListener('change',syncDetails);syncDetails();
 const sample=()=>{
   draft.color=$('#color').value;draft.size=+$('#size').value;draft.background=+$('#bg').value;
   $('#sizeValue').textContent=draft.size+' px';$('#bgValue').textContent=draft.background+'%';applyAppearance($('#sample'),draft);
 };
 ['#color','#size','#bg'].forEach(s=>$(s).oninput=sample);sample();
 $('#minimal').onclick=()=>{for(const k of ['showHints','showQuestion','showReason','showSource','showModel','tools','copy','color','background','size'])draft[k]=defaults[k];renderTab(4);};
 $('#classic').onclick=()=>{Object.assign(draft,{showQuestion:true,showReason:true,showSource:true,showModel:true,tools:true,background:84,size:18,color:'#ffffff'});renderTab(4);};
 $('#position').onclick=()=>{storage.set('position',null);feedback('已重置，下次搜题时生效。');};
}
// 录制和实际触发共用物理键位，大小写锁定不影响字母，小键盘与主键盘分开记录。
const extraKeys=new Map(Object.entries({
 Space:'空格',ArrowUp:'↑',ArrowDown:'↓',ArrowLeft:'←',ArrowRight:'→',
 Minus:'-',Equal:'=',BracketLeft:'[',BracketRight:']',Backslash:'\\',
 Semicolon:';',Quote:"'",Backquote:'`',Comma:',',Period:'.',Slash:'/'
}));
function keyName(e){
 if(e.metaKey||e.isComposing||e.keyCode===229||e.repeat)return '';
 const key=/^(Key[A-Z]|Digit\d|F([1-9]|1[0-2]))$/.test(e.code)?e.code.replace(/^(Key|Digit)/,''):
   /^Numpad\d$/.test(e.code)?'小键盘 '+e.code.slice(-1):extraKeys.get(e.code);
 if(!key)return '';
 return [e.ctrlKey?'Ctrl':'',e.altKey?'Alt':'',e.shiftKey?'Shift':'',key].filter(Boolean).join('+');
}
function keyPage(){
 pane.innerHTML=heading('快捷键','点击右侧按键，再按想使用的单键或组合键。也可以一次切换四个快捷键。')+
 '<div class="row" style="margin:14px 0 4px"><button class="primary" id="singleKeys">改用单键 Q / W / E / S</button><button id="resetKeys">恢复默认快捷键</button></div>'+
 keyNames.map((n,i)=>`<div class="line"><b>${n}</b><button data-key="${i}">${esc(draft.keys[i])}</button></div>`).join('')+
 '<div class="box"><p>支持字母、数字、小键盘数字、F1–F12、方向键、空格和常用标点。输入框和编辑区内不触发。若与网页快捷键冲突，请换一个键。</p></div>';
 $$('[data-key]').forEach(b=>{
   b.onclick=()=>{b.textContent='请按键…';b.focus();};
   b.onblur=()=>b.textContent=draft.keys[+b.dataset.key];
   b.onkeydown=e=>{
     if(['Escape','Tab','Enter'].includes(e.key))return;
     e.preventDefault();e.stopPropagation();
     const key=keyName(e),i=+b.dataset.key;
     if(!key){
       if(!e.repeat&&!['Shift','Control','Alt'].includes(e.key))feedback('暂不支持这个按键，请换一个。',true);
       return;
     }
     const other=draft.keys.indexOf(key);
     if(other>=0&&other!==i)return feedback('快捷键重复，已用于「'+keyNames[other]+'」。',true);
     draft.keys[i]=key;b.textContent=key;feedback('保存设置后生效。');
   };
 });
 $('#singleKeys').onclick=()=>{draft.keys=['Q','W','E','S'];renderTab(5);};
 $('#resetKeys').onclick=()=>{draft.keys=[...defaults.keys];renderTab(5);};
}
function historyPage(){
 const rows=storage.get('history',[]);
 pane.innerHTML=heading('搜题历史','默认关闭。启用后只在本机保存最近 50 次文字搜题，不存截图。')+
 `<div class="row between" style="margin:12px 0">${toggle('history','保存搜题历史')}<button id="erase">清空记录</button></div>`+
 (rows.map(r=>`<div class="line"><div><small>${esc(new Date(r.time).toLocaleString())}</small><br><b>${esc(r.q)}</b><p>${esc(r.answer)}</p></div></div>`).join('')||'<p>还没有保存的记录。</p>');
 $('#erase').onclick=()=>{if(confirm('清空本机搜题历史？')){storage.set('history',[]);renderTab(6);}};
}
$$('[data-tab]').forEach(b=>b.onclick=()=>renderTab(+b.dataset.tab));
$('.close').onclick=closeSettings;
$('#save').onclick=()=>{
 const m=models[draft.primary];
 if(draft.mode!=='offline'&&(!m.key||!m.text))return feedback('请配置主模型和 Key，或选择仅本地题库。',true);
 draft.compare=draft.compare.filter(i=>models[i].key&&models[i].text&&i!==draft.primary);
 try{
   models.forEach((p,i)=>storage.set('model.'+i,p));storage.set('settings',draft);
   config=draft;closeSettings();notify('设置已保存',1400);
 }catch{feedback('设置保存失败，请检查脚本猫存储。',true);}
};
root.addEventListener('keydown',e=>{
 if(e.key==='Escape'){closeSettings();e.preventDefault();}
 e.stopPropagation();
});
