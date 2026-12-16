
// 只解析工作簿的首张表、字符串和内联值。不加载外部关系或执行公式。
const utf8=new TextEncoder();
function crc32(bytes){
 let crc=-1;
 for(const byte of bytes){
   crc^=byte;
   for(let n=0;n<8;n++)crc=(crc>>>1)^((crc&1)?0xedb88320:0);
 }
 return (crc^-1)>>>0;
}
async function workbook(file){
 if(file.size>16*1024*1024)fail('文件超过 16 MB，请分批导入。');
 const bytes=new Uint8Array(await file.arrayBuffer()),dv=new DataView(bytes.buffer);
 const u16=k=>dv.getUint16(k,true),u32=k=>dv.getUint32(k,true);
 const entries=new Map(),decode=b=>new TextDecoder().decode(b);
 let end=bytes.length-22;
 while(end>=0&&u32(end)!==0x06054b50)end--;
 if(end<0||u16(end+10)>1000)fail('无法读取此工作簿，请另存为普通 .xlsx。');
 let pos=u32(end+16),budget=40*1024*1024;
 for(let i=0;i<u16(end+10);i++){
    if(u32(pos)!==0x02014b50)fail('工作簿目录不完整');
    const size=u16(pos+28);
    const path=decode(bytes.slice(pos+46,pos+46+size));
    entries.set(path,pos);
    pos+=46+size+u16(pos+30)+u16(pos+32);
 }
 async function xml(path){
   const p=entries.get(path);
   if(p===undefined)fail('缺少工作簿内容，请使用标准 .xlsx。');
   const size=u32(p+24),zsize=u32(p+20),offset=u32(p+42),method=u16(p+10);
   if((budget-=size)<0||u16(p+8)&1||![0,8].includes(method))fail('工作簿过大或已加密');
   const start=offset+30+u16(offset+26)+u16(offset+28);
   let data=bytes.subarray(start,start+zsize);
   if(method===8){
     const reader=new Blob([data]).stream().pipeThrough(new DecompressionStream('deflate-raw')).getReader();
     data=new Uint8Array(size);let i=0;
     while(true){
       const {value,done}=await reader.read();if(done)break;
       if(i+value.length>size){await reader.cancel();fail('工作簿解压失败');}
       data.set(value,i);i+=value.length;
     }
     if(i!==size)fail('工作簿解压不完整');
   }
   if(crc32(data)!==u32(p+16))fail('文件校验失败');
   const text=decode(data);
   if(/<!DOCTYPE|<!ENTITY/i.test(text))fail('不支持含文档实体的表格');
   const doc=new DOMParser().parseFromString(text,'application/xml');
   if(doc.querySelector('parsererror'))fail('表格格式有误');
   return doc;
 }
 const tags=(el,tag)=>Array.from(el.getElementsByTagNameNS('*',tag));
 const asText=el=>tags(el,'t').map(n=>n.textContent).join('');
 let path='xl/worksheets/sheet1.xml';
 if(entries.has('xl/workbook.xml')&&entries.has('xl/_rels/workbook.xml.rels')){
   const first=tags(await xml('xl/workbook.xml'),'sheet')[0];
   const id=first?.getAttribute('r:id')||Array.from(first?.attributes||[]).find(a=>a.localName==='id')?.value;
   const target=tags(await xml('xl/_rels/workbook.xml.rels'),'Relationship').find(a=>a.getAttribute('Id')===id)?.getAttribute('Target');
   if(target&&/^(?:\/xl\/)?worksheets\/[\w.-]+\.xml$/.test(target))path=target.startsWith('/')?target.slice(1):'xl/'+target;
 }
 const shared=entries.has('xl/sharedStrings.xml')?tags(await xml('xl/sharedStrings.xml'),'si').map(asText):[];
 const rows=tags(await xml(path),'row');
 if(rows.length>15001)fail('单次最多 15000 题，请分批导入。');
 return rows.map(tr=>{
   const result=[];
   for(const cell of tags(tr,'c')){
     const col=/^([A-L])\d+$/.exec(cell.getAttribute('r')||'');
     if(!col)continue;
     if(tags(cell,'f').length)fail('第 '+cell.getAttribute('r')+' 格有公式，请先粘贴为值。');
     const type=cell.getAttribute('t'),v=tags(cell,'v')[0]?.textContent||'';
     result[col[1].charCodeAt(0)-65]=type==='s'?shared[Number(v)]:type==='inlineStr'?asText(cell):v;
   }
   return result;
 });
}
function exportBook(data,name){
 const rows=[headers,...data.map(q=>[q.type,q.stem,...Array.from(letters,(_,i)=>q.options[i]||''),q.answer,q.reason])];
 const doc='http://schemas.openxmlformats.org/officeDocument/2006/relationships';
 const pkg='http://schemas.openxmlformats.org/package/2006/relationships';
 const main='http://schemas.openxmlformats.org/spreadsheetml/2006/main';
 const mime='application/vnd.openxmlformats-officedocument.spreadsheetml.';
 const parts={
   '[Content_Types].xml':`<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="${mime}sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="${mime}worksheet+xml"/></Types>`,
   '_rels/.rels':`<Relationships xmlns="${pkg}"><Relationship Id="rId1" Type="${doc}/officeDocument" Target="xl/workbook.xml"/></Relationships>`,
   'xl/workbook.xml':`<workbook xmlns="${main}" xmlns:r="${doc}"><sheets><sheet name="学不通题库" sheetId="1" r:id="rId1"/></sheets></workbook>`,
   'xl/_rels/workbook.xml.rels':`<Relationships xmlns="${pkg}"><Relationship Id="rId1" Type="${doc}/worksheet" Target="worksheets/sheet1.xml"/></Relationships>`,
   'xl/worksheets/sheet1.xml':`<worksheet xmlns="${main}"><cols><col min="1" max="12" width="22" customWidth="1"/></cols><sheetData>${rows.map((row,i)=>`<row r="${i+1}">${row.map((s,j)=>`<c r="${String.fromCharCode(65+j)}${i+1}" t="inlineStr"><is><t xml:space="preserve">${esc(s).replace(/[\x00-\x08\x0b\x0c\x0e-\x1f]/g,'')}</t></is></c>`).join('')}</row>`).join('')}</sheetData></worksheet>`
 };
 const two=v=>[v&255,(v>>>8)&255],four=v=>[...two(v),...two(v>>>16)];
 const local=[],dir=[];let offset=0;
 for(const [file,text] of Object.entries(parts)){
   const key=utf8.encode(file),body=utf8.encode(text);
   const common=[...two(20),...four(0),...two(0),...two(33),...four(crc32(body)),...four(body.length),...four(body.length),...two(key.length),...two(0)];
   const header=Uint8Array.from([...four(0x04034b50),...common,...key]);
   local.push(header,body);
   dir.push(...four(0x02014b50),...two(20),...common,...four(0),...two(0),...four(0),...four(offset),...key);
   offset+=header.length+body.length;
 }
 const n=Object.keys(parts).length;
 const tail=Uint8Array.from([...dir,...four(0x06054b50),...four(0),...two(n),...two(n),...four(dir.length),...four(offset),...two(0)]);
 const a=document.createElement('a');
 a.href=URL.createObjectURL(new Blob([...local,tail],{type:mime+'sheet'}));a.download=name+'.xlsx';a.click();setTimeout(()=>URL.revokeObjectURL(a.href),30000);
}
