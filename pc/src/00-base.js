// ==UserScript==
// @name         学不通 PC
// @namespace    https://github.com/1XUDA/xuebutong/pc
// @version      1.0.0-beta.9
// @icon         https://xudaco.online/xuebutong-site/assets/icon.png
// @description  全站版。默认 Alt+Q 搜题，Alt+S 打开设置，可改为单键。支持 7.0 Excel 题库和自带模型。
// @match        http://*/*
// @match        https://*/*
// @run-at       document-idle
// @inject-into  content
// @grant        GM_getValue
// @grant        GM_setValue
// @grant        GM_registerMenuCommand
// @grant        GM_xmlhttpRequest
// @grant        GM_setClipboard
// @connect      api.deepseek.com
// @connect      api.openai.com
// @connect      dashscope.aliyuncs.com
// @connect      open.bigmodel.cn
// @connect      api.moonshot.cn
// @connect      api.siliconflow.cn
// @connect      api.hunyuan.cloud.tencent.com
// @connect      ark.cn-beijing.volces.com
// @license      PolyForm-Noncommercial-1.0.0
// ==/UserScript==

(() => {
'use strict';
if (!['text/html','application/xhtml+xml'].includes(document.contentType) || !document.body) return;
const demo = false;
const version='1.0 · 全站版';
const providers=[
 ['DeepSeek','https://api.deepseek.com/v1','deepseek-chat'],
 ['阿里云百炼 · 千问','https://dashscope.aliyuncs.com/compatible-mode/v1','qwen-plus'],
 ['OpenAI','https://api.openai.com/v1','gpt-4o-mini'],
 ['智谱','https://open.bigmodel.cn/api/paas/v4','glm-4.6v-flash'],
 ['Kimi','https://api.moonshot.cn/v1','kimi-k3.1-pro'],
 ['硅基流动','https://api.siliconflow.cn/v1',''],
 ['腾讯混元','https://api.hunyuan.cloud.tencent.com/v1','hunyuan-turbos-latest'],
 ['火山方舟 · 豆包','https://ark.cn-beijing.volces.com/api/v3','']
];
const storage = {
 get(k,f){try{return JSON.parse(GM_getValue('pc1.'+k,'null'))??f;}catch{return f;}},
 set(k,v){GM_setValue('pc1.'+k,JSON.stringify(v));}
};
const defaults={
 mode:'offline', enabled:true, primary:0, compare:[], visionSource:0, prompt:'',
 displayVersion:2,color:'#e1af32',size:26,background:0,showQuestion:false,showSource:false,showReason:false,
 showModel:false,tools:false,copy:false,history:false,showHints:true,
 keys:['Alt+Q','Alt+W','Alt+E','Alt+S']
};
function loadConfig(){
 const saved=storage.get('settings',{});
 // 升级后只显示答案。保留按键和外观，用户仍可在设置中主动开启详情。
 if(!saved.displayVersion){
   for(const key of ['showQuestion','showSource','showReason','showModel','tools'])delete saved[key];
 }
 return {...defaults,...saved};
}
let config=loadConfig();
const profile=i=>storage.get('model.'+i,{text:providers[i][2],vision:'',key:'',models:[],verified:''});
const esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const fail=s=>{throw new Error(s);};
const clamp=(x,a,b)=>Math.min(b,Math.max(a,x));
const letters='ABCDEFGH';
const types=['单选题','多选题','判断题','填空题','简答题'];
const headers=['题型','题目',...Array.from(letters,c=>'选项'+c),'正确答案','解析'];
const width=s=>String(s??'').replace(/[！-～]/g,c=>String.fromCharCode(c.charCodeAt(0)-65248));
const norm=s=>width(s).replace(/[\u200b\ufeff]/g,'').trim().replace(/(?<=[a-z0-9])\s+(?=[a-z0-9])/gi,'\u0001').replace(/\s+/g,'').replace(/\u0001/g,' ');
const stem=s=>width(s).trim().replace(/^(?:第[\d一二三四五六七八九十]+题|[0-9]{1,4}[.、)](?!\d))\s*/,'').trim();
const plain=s=>String(s??'').replace(/\r/g,'').replace(/\u00a0/g,' ').replace(/[ \t]+/g,' ').trim();
const optionsKey=arr=>arr.map(norm).sort();
const fingerprint=q=>JSON.stringify([norm(q.stem),optionsKey(q.options)]);
function validateQuestion(q) {
 if(norm(q.stem).length<2 || q.stem.length>5000) fail('题干不完整或过长，请选中一道完整的题。');
 if(q.options.length>8 || q.options.length===1 || q.options.some(o=>!norm(o)) || new Set(optionsKey(q.options)).size!==q.options.length)
   fail('选项不完整或重复，请选中完整题目或使用截图。');
 if(q.type?.endsWith('选题') && q.options.length<2) fail('没有读到完整选项，请选中题干和全部选项。');
 return q;
}
// 网页常把题干和所有选项排在一行。只在出现成组的 A、B 标记时拆分。
function questionLines(raw){
 const text=width(plain(raw));
 if(!/(?:^|\s)A[.、:)]/.test(text)||!/(?:^|\s)B[.、:)]/.test(text))return text;
 return text.replace(/[ \t]+(?=[A-H][.、:)])/g,'\n');
}
function parseQuestion(raw){
 const lines=questionLines(raw).split(/\n+/).map(s=>s.trim()).filter(Boolean);
 if(!lines.length) fail('没有读到文字，请先选中题干和选项。');
 const head=[],options=[];
 let type='';
 for(let line of lines){
   const m=line.match(/^([A-H])(?:\s*[.、:)】]\s*|\s+|$)(.*)$/);
   if(m){
     if(letters[options.length]!==m[1]) fail('发现多道题或缺失选项，请只选中一道完整题。');
     options.push(m[2]);continue;
   }
   if(options.length){options[options.length-1]=plain(options.at(-1)+'\n'+line);continue;}
   if(!head.length) {
     line=stem(line);
     const kind=line.match(/^(?:【|\[|\()?(单选题|多选题|判断题|简答题|填空题|单项选择题|多项选择题|单选|多选)(?=[\s,，:】\])]|$)/);
     if(kind) {
       type=kind[1].replace('项选择','选').replace(/选$/,'选题');
       line=line.slice(kind[0].length).replace(/^(?:[\s,，]*\d+(?:\.\d+)?\s*分)?[\s】\]):]*/,'');
     }
     line=line.replace(/^\(\s*\d+(?:\.\d+)?\s*分\s*\)\s*/,'');
     if(/^\d+[.、]?$/.test(line)&&lines.length>1&&!head.length)continue;
   }
   if(line)head.push(line);
 }
 return validateQuestion({type,stem:head.join('\n').replace(/\s*[\(【]\s*\d+(?:\.\d+)?\s*分\s*[\)】]\s*$/,''),options});
}
const questionText=q=>[q.type,q.stem,...q.options.map((o,i)=>letters[i]+'. '+o)].filter(Boolean).join('\n');
function canonical(q,answer){
 const a=width(answer).trim();
 if(!a || a.length>8000)fail('答案为空或过长');
 if(!q.options.length)return a;
 let code=a.toUpperCase().replace(/[\s、,;]+/g,'');
 if(!/^[A-H]+$/.test(code)) {
   const idx=q.options.findIndex(o=>norm(o)===norm(a));
   if(idx<0)fail('答案无法对应到当前选项');
   code=letters[idx];
 }
 if(new Set(code).size!==code.length||[...code].some(c=>letters.indexOf(c)>=q.options.length)||(q.type==='单选题'&&code.length!==1))
   fail('答案与当前选项不一致');
 return [...code].sort().join('');
}
function rowToEntry(row){
 const [type,subject,...tail]=row.map(plain);
 if(!types.includes(type))fail('题型不支持');
 const options=tail.slice(0,8);
 while(options.length&&!options.at(-1))options.pop();
 if(!type.endsWith('选题')&&options.length)fail('非选择题不能带选项');
 const q=validateQuestion({type,stem:stem(subject),options});
 return {...q,answer:canonical(q,tail[8]),reason:tail[9]||''};
}
const knowledge=e=>JSON.stringify(e.options.length?[...e.answer].map(c=>norm(e.options[letters.indexOf(c)])).sort():[norm(e.answer)]);
const bank=()=>storage.get('bank',[]);
function lookup(q){
 const key=fingerprint(q);
 const matches=bank().filter(e=>(!q.type||e.type===q.type)&&fingerprint(e)===key);
 if(matches.length!==1)return null;
 const e=matches[0];
 const answer=e.options.length?[...e.answer].map(c=>{
   const opt=e.options[letters.indexOf(c)];
   return letters[q.options.findIndex(t=>norm(t)===norm(opt))];
 }).sort().join(''):e.answer;
 return {answer:canonical(q,answer),reason:e.reason,source:'本地题库',model:''};
}
function prepareRows(rows){
 const row=rows.shift()||[];
 const head=row.map(norm);
 while(head.length&&!head.at(-1))head.pop();
 const legacy=[...headers.slice(0,6),...headers.slice(10)];
 const old=head.join('|')===legacy.join('|');
 if(!old&&head.join('|')!==headers.join('|'))fail('请使用学不通 7.0 的 12 列模板或旧版 8 列模板。');
 const initial=bank();
 const check=new Map(initial.map(e=>[e.type+fingerprint(e),knowledge(e)]));
 const added=[],errors=[];
 let duplicate=0;
 rows.forEach((r,i)=>{
   if(!r.some(v=>plain(v)))return;
   try{
     const row=Array.from({length:old?8:12},(_,k)=>r[k]??'');
     if(old)row.splice(6,0,'','','','');
     const item=rowToEntry(row);
     const key=item.type+fingerprint(item);
     if(check.has(key)){
       if(check.get(key)!==knowledge(item))fail('与已有答案冲突');
       duplicate++;return;
     }
     check.set(key,knowledge(item));added.push(item);
   }catch(e){errors.push('第 '+(i+2)+' 行 · '+e.message);}
 });
 return {added,duplicate,errors,initial};
}
