from pathlib import Path
import json,zipfile,sys,base64
root=Path(__file__).parent.resolve()
src=root/'src'
dist=root/'dist'
dist.mkdir(exist_ok=True)
script='\n'.join(p.read_text('utf-8') for p in sorted(src.glob('*.js')))+'\n'
script=script.replace("/*CSS*/''",json.dumps((src/'40-ui.css').read_text('utf-8'),ensure_ascii=False))
icon='data:image/png;base64,'+base64.b64encode((src/'ic_launcher.png').read_bytes()).decode('ascii')
script=script.replace('ENCODED_APP_ICON',icon)
scriptfile=dist/'xuebutong-pc-1.0.user.js'
scriptfile.write_bytes(script.encode())
def practice(name,mode):
    s=(root/'tests'/'practice.html').read_text(encoding='utf-8')
    demo=(root/'tests'/'mock.js').read_text('utf-8')+script.replace('const demo = false;',f'const demo = {mode};')
    html=s.replace('ENCODED_APP_ICON',icon).replace('<!--SCRIPT-->',('<script>\n'+demo+'\n</script>') if mode else '')
    if mode=='true':
        install=(root/'tests/install.html').read_text('utf-8').replace('ENCODED_USERSCRIPT',base64.b64encode(scriptfile.read_bytes()).decode())
        html=html.replace('<small>1.0 测试版　/　离线练习</small>',install)
    name.write_bytes(html.encode('utf-8'))
if (root/'tests'/'practice.html').exists():
    practice(dist/'双击体验-学不通.html','true')
    practice(root/'tests'/'blank.html',None)
    practice(root/'tests'/'mock.html','false')
    import openpyxl
    from openpyxl.styles import Font,PatternFill,Alignment
    from openpyxl.utils import get_column_letter
    wb=openpyxl.Workbook()
    ws=wb.active
    ws.title="学不通题库"
    ws.append(['题型','题目',*['选项'+c for c in 'ABCDEFGH'],'正确答案','解析'])
    for entry in json.loads((root/'tests'/'mock.js').read_text('utf-8').split('const samples=')[1].split(';\n')[0]):
        ops=entry['options']
        ws.append([entry['type'],entry['stem'],*ops,*(['']*(8-len(ops))),entry['answer'],entry['reason']])
    for i,sz in enumerate([11,46]+[15]*8+[19,50],1):
        ws.column_dimensions[get_column_letter(i)].width=sz
        cell=ws.cell(1,i)
        cell.fill=PatternFill('solid',fgColor='B62034')
        cell.font=Font(color='FFFFFF',bold=True)
        cell.alignment=Alignment(horizontal='center',vertical='center')
    ws.freeze_panes='C2'
    ws.row_dimensions[1].height=28
    wb.save(dist/'学不通-示例题库.xlsx')
if 'release' in sys.argv:
    package=dist/'xuebutong-pc-1.0.0-beta.9.zip'
    with zipfile.ZipFile(package,'w',zipfile.ZIP_DEFLATED) as z:
        for f in [dist/'双击体验-学不通.html',scriptfile,root/'使用说明.txt',dist/'学不通-示例题库.xlsx']:
            z.write(f,f.name)
        z.write(root.parent/'LICENSE','LICENSE.txt')
    print(package)
print(scriptfile,scriptfile.stat().st_size)
