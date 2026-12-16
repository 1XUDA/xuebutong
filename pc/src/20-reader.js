
// 只从可见练习内容取题，绝不读表单值、脚本、隐藏字段或题目以外的页面数据。
const blockSelector='.questionLi,.question-item,.questionItem,.question-box,.TiMu,.singleQuesId,.questionWrap,.subject-item,.test-item,.quiz-question,.question,[data-question-id],fieldset';
const headSelector='.mark_name,.Zy_TItle,.Zy_Title,.question-stem,.question-title,.questionTitle,.subject_des,.qt_title,.stem,.topic-title,legend';
const pickSelector='.mark_letter li,.Zy_ulTop li,.answerBg li,.question-options li,.options li,.option-item,.option,[role="radio"],[role="checkbox"],label';
const editable='input:not([type="radio"],[type="checkbox"]),textarea,select,[contenteditable]:not([contenteditable="false"]),[role="textbox"],[role="searchbox"]';
const omit=editable+',input,script,style,noscript,template,button,nav,form[role="search"],[hidden],[aria-hidden="true"],.answer-analysis,.analysis,.mark_answer,.marking_answer,.rightAnswer,.correct-answer,.answer-key,.result-info,.question-score';
const onScreen=e=>{
 const r=e.getBoundingClientRect();
 return r.width>0&&r.height>0&&r.left<innerWidth&&r.top<innerHeight&&r.bottom>0&&r.right>0;
};
function drawn(e){
 if(!e.isConnected||e.closest('[hidden],[aria-hidden="true"]'))return false;
 return e.checkVisibility?e.checkVisibility({checkOpacity:true,checkVisibilityCSS:true}):!!e.getClientRects().length;
}
function visibleText(el){
 let count=0;
 function read(node){
   if(++count>2000)fail('题目区域过大，请选中单道题。');
   if(node.nodeType===3)return node.parentElement?.closest('pre')?node.data:node.data.replace(/[\t\r\n ]+/g,' ');
   if(node.nodeType!==1||node===host||node.matches(omit))return '';
   if(node.tagName==='BR')return '\n';
   const style=getComputedStyle(node);
   if(style.display==='none'||style.visibility==='hidden'||style.opacity==='0')return '';
   if(['IMG','CANVAS','SVG','VIDEO','MATH'].includes(node.tagName.toUpperCase())){
     if(node.getBoundingClientRect().width>13)return ' ⟦图形⟧ ';
     return '';
   }
   const text=Array.from(node.childNodes,read).join('');
   if(node.tagName==='SUP')return '^('+text+')';
   if(node.tagName==='SUB')return '_('+text+')';
   return /^(block|list-item|table-row|flex|grid)/.test(style.display)?'\n'+text+'\n':text;
 }
 return plain(read(el)).replace(/ *\n[ \n]*/g,'\n');
}
const looksLikePrompt=t=>/[?？]|[（(]\s*[)）]|_{2,}|(?:单选|多选|判断|填空|简答|选择)题/.test(t);
function extract(el,generic=false){
 const heads=[...el.querySelectorAll(headSelector)].filter(n=>drawn(n)&&!n.closest(omit)&&!n.parentElement.closest(headSelector));
 if(heads.length>1)fail('这里有多道题，请把鼠标移到一道题上或选中题目。');
 let opts=[...el.querySelectorAll(pickSelector)].filter(n=>drawn(n)&&!n.closest(omit));
 if(opts.length<2){
   const list=[...el.querySelectorAll('ol,ul')].filter(n=>drawn(n)&&!n.closest(omit));
   if(list.length===1)opts=[...list[0].children].filter(n=>n.matches('li')&&drawn(n)&&!n.closest(omit));
 }
 if(opts.length>32)fail('请选择一道完整的题目。');
 opts=opts.filter(n=>!opts.some(o=>o!==n&&o.contains(n)));
 let title=heads[0];
 if(!title&&opts.length>=2){
   const prompts=[...el.querySelectorAll('h1,h2,h3,h4,h5,h6,p,strong,dt,[role="heading"],:scope > div,:scope > span')]
     .filter(n=>drawn(n)&&!n.closest(omit)&&!n.contains(opts[0])&&(n.compareDocumentPosition(opts[0])&Node.DOCUMENT_POSITION_FOLLOWING))
     .filter(n=>looksLikePrompt(visibleText(n)));
   const independent=prompts.filter(n=>!prompts.some(o=>n!==o&&o.contains(n)));
   if(independent.length>1)fail('请直接选中一道题的题干和选项。');
   title=independent[0];
 }
 if(title&&opts.length>=2&&opts.every(n=>!title.contains(n))){
   return formatChoices(title,opts);
 }
 const raw=visibleText(el);
 if(!generic)return raw;
 const lines=questionLines(raw).split('\n').map(line=>line.trim()).filter(Boolean);
 if(lines.length>=3&&/^A(?:[ .、:)]|$)/.test(lines[1])&&/^B(?:[ .、:)]|$)/.test(lines[2])&&
    lines.slice(1).every(line=>/^[A-H](?:[ .、:)]|$)/.test(line)))return raw;
 return '';
}
function formatChoices(title,opts){
   if(opts.length>8)fail('选项过多，请选中完整的一道题。');
   const titleText=visibleText(title).replace(/^(\d+[.、])\s*\n/,'$1 ');
   const items=opts.map((n,i)=>{
     const raw=width(visibleText(n));
     // 有些练习页将选项字母放在独立的 span 中，正文紧挨字母，无分隔符。
     const marker=n.firstElementChild;
     const initial=marker&&drawn(marker)&&!marker.matches(omit)?width(visibleText(marker)):'';
     const match=raw.match(/^([A-H])(?:\s*[.、:)】]\s*|\s+)/)||
       (raw.length>1&&/^[A-H]$/.test(initial)&&raw.startsWith(initial)?[initial,initial]:null);
     if(match&&match[1]!==letters[i])fail('选项标记不连续，请选中整题或截图。');
     return letters[i]+'. '+raw.slice(match?.[0].length||0);
   });
   return [titleText,...items].join('\n');
}
// 处理正文直接由段落和列表拼成、没有独立题目容器的文章。
function pairedList(pointed){
 const heading='h1,h2,h3,h4,h5,h6,p,dt,[role="heading"]';
 const list=pointed.closest('ul,ol')||pointed.closest(heading)?.nextElementSibling;
 const title=list?.previousElementSibling;
 if(!list?.matches('ol,ul')||!title?.matches(heading)||list.closest(omit)||title.closest(omit)||
    !drawn(list)||!drawn(title)||list.childElementCount>8||!looksLikePrompt(visibleText(title)))return null;
 const read=()=>{
   if(list.previousElementSibling!==title||!drawn(list)||!drawn(title))return '';
   const opts=[...list.children].filter(n=>n.matches('li')&&drawn(n)&&!n.closest(omit));
   if(opts.length<2||opts.some(n=>n.querySelector('ul,ol')))return '';
   return formatChoices(title,opts);
 };
 const raw=read();
 return raw?{area:title.contains(pointed)?title:list,raw,read}:null;
}
// 只沿鼠标所在的小块向上定位，不把整个页面当成题干交给模型。
function nearbyQuestion(pointed){
 if(!pointed||pointed===host||pointed.closest(omit))return null;
 const pair=pairedList(pointed);
 if(pair)return pair;
 let simple=null;
 for(let n=pointed;n&&!n.matches('body,html');n=n.parentElement){
   if(n===host||n.childElementCount>40||n.getElementsByTagName('*').length>300)break;
   if(!n.matches('div,p,pre,article,section,li,td,tr,main,form,blockquote,dl,fieldset,[role="group"],[role="radiogroup"]'))continue;
   if(n.querySelector(blockSelector)||n.querySelectorAll(headSelector).length>1)break;
   if(n.querySelector('input[type="password"]'))break;
   const raw=extract(n,true);
   if(raw)return {area:n,raw,read:()=>extract(n,true)};
   if(!simple&&n.matches('p,pre,div,blockquote')&&n.childElementCount<=2){
     const t=visibleText(n);
     if(t.length<=600&&!t.includes('\n')&&/^[^?？]+[?？]$/.test(t))simple=n;
   }
 }
 if(simple&&!simple.parentElement.querySelector('ul,ol,label,[role="radio"],[role="checkbox"]')&&
    !/^\s*A[.．、:：)） ]/.test(simple.nextElementSibling?.textContent||'')){
   return {area:simple,raw:visibleText(simple),read:()=>visibleText(simple)};
 }
 return null;
}
let pointer=null;
document.addEventListener('pointermove',e=>{
 if(e.isTrusted&&e.target!==host)pointer={x:e.clientX,y:e.clientY};
},{passive:true,capture:true});
function readQuestion(){
 const selection=window.getSelection();
 let area,raw,read,selected=false;
 if(selection?.rangeCount&&!selection.isCollapsed&&selection.toString().trim()){
   const range=selection.getRangeAt(0).cloneRange();
   const ancestor=range.commonAncestorContainer;
   area=ancestor.nodeType===1?ancestor:ancestor.parentElement;
   if(!area||area===host||area.closest(omit)||!onScreen(range))fail('请选中网页中的题目文字。');
   raw=selection.toString().trim();selected=true;
   if(raw.length>6000)fail('请选择一题，最多 6000 字。');
   const snapshot=range.toString();
   read=()=>onScreen(range)&&range.toString()===snapshot?raw:'';
   // 选中完整的无字母列表时，仅在内容完全一致时补足选项序号。
   const container=range.startContainer;
   const start=container.nodeType===1?(container.childNodes[range.startOffset]||container):container;
   const pair=raw.includes('\n')&&pairedList(start.nodeType===1?start:start.parentElement);
   if(pair&&norm(pair.raw.replace(/\n[A-H]\. /g,'\n'))===norm(raw)){
     raw=pair.raw;
     read=()=>onScreen(range)&&range.toString()===snapshot?pair.read():'';
   }
 }else{
   let pointed=pointer&&document.elementFromPoint(pointer.x,pointer.y);
   if(pointed?.matches('input[type="radio"],input[type="checkbox"]'))pointed=pointed.labels?.[0]||pointed.parentElement;
   if(pointed?.closest(editable))fail('请将鼠标移到题干上，或选中题目。');
   area=pointed?.closest(blockSelector);
   if(!area)({area,raw,read}=nearbyQuestion(pointed)||{});
   if(!area){
     const visible=[...document.querySelectorAll(blockSelector)].filter(n=>onScreen(n)&&drawn(n));
     const choices=visible.filter(n=>!visible.some(o=>n!==o&&n.contains(o)));
     if(choices.length!==1)fail(choices.length?'请将鼠标移到目标题上，或选中一道题。':'未定位到题目，请选中题干和全部选项后重试。');
     area=choices[0];
   }
   if(!drawn(area)||!onScreen(area)||area.closest(omit))fail('请滚动到题目所在位置。');
   if(area.querySelector('input[type="password"]'))fail('请在表单外选中题目。');
   if(!read){read=()=>extract(area);raw=read();}
 }
 if(!raw||raw.length>6000)fail('请选择一题，最多 6000 字。');
 if(raw.includes('⟦图形⟧'))fail('题面包含图片或公式，请使用框选截图。');
 const q=parseQuestion(raw);
 if(!selected&&!q.options.length&&!q.type&&!looksLikePrompt(q.stem)&&!area.querySelector(headSelector))fail('无法确认题干，请用鼠标选中题目后重试。');
 if(!selected&&area.matches('fieldset')&&!q.type&&!looksLikePrompt(q.stem))fail('请手动选中题干和选项。');
 return {q,valid:()=>area.isConnected&&drawn(area)&&onScreen(area)&&read()===raw};
}
