// 离线练习页的内存实现，刷新后重置。安装到脚本猫的脚本不含此文件。
const samples=[
 {"type":"多选题","stem":"以下哪些是行星？","options":["地球","太阳","火星","月球"],"answer":"AC","reason":"地球和火星是行星，太阳是恒星，月球是地球的卫星。"},
 {"type":"单选题","stem":"1 千瓦时等于多少焦耳？","options":["3600 J","360000 J","3600000 J","36000000 J"],"answer":"C","reason":"1 千瓦时等于 1000 瓦乘以 3600 秒。"},
 {"type":"简答题","stem":"水的化学式是什么？","options":[],"answer":"H₂O","reason":"一个水分子由两个氢原子和一个氧原子构成。"},
 {"type":"判断题","stem":"声音可以在真空中传播。","options":[],"answer":"错误","reason":"声音的传播需要介质。"},
 {"type":"多选题","stem":"以下哪些数字是质数？","options":["1","2","3","4","5","6","7","8"],"answer":"BCEG","reason":"2、3、5、7 只有 1 和自身这两个正因数。"}
];
const temporaryStore=new Map([['pc1.bank',JSON.stringify(samples)]]);
const GM_getValue=(k,f)=>temporaryStore.get(k)??f;
const GM_setValue=(k,v)=>{
 temporaryStore.set(k,v);
 if(k==='pc1.settings'){
   const {keys}=JSON.parse(v);
   document.querySelectorAll('[data-demo-key]').forEach(el=>el.textContent=keys[+el.dataset.demoKey].replaceAll('+',' + '));
 }
};
const GM_registerMenuCommand=()=>{};
const GM_setClipboard=t=>navigator.clipboard.writeText(t);
function GM_xmlhttpRequest(){throw Error('体验页面禁用外部接口');}
