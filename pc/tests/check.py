from pathlib import Path
import os,json,sys,openpyxl,shutil
from playwright.sync_api import sync_playwright,expect
h=Path(__file__).parent.resolve()
dist=h.parent/'dist'
def run(p):
    problems=[]
    p.set_default_timeout(4500)
    p.on('pageerror',lambda e:problems.append(str(e)))
    p.add_init_script("""const orig=Element.prototype.attachShadow;
    Element.prototype.attachShadow=function(o){return orig.call(this,{...o,mode:'open'})}""")
    p.goto((dist/'双击体验-学不通.html').as_uri())
    p.screenshot(path=h/'practice.png')
    key=p.keyboard.press
    a=p.locator('.answer')
    expect.set_options(timeout=2400)
    key('Alt+q')
    if problems:raise Exception(problems)
    expect(p.locator('.toast')).to_be_hidden()
    expect(a).to_have_text('AC')
    expect(a).to_be_visible()
    assert a.evaluate("e=>getComputedStyle(e).backgroundColor").endswith(', 0)')
    p.screenshot(path=h/'answer.png')
    key('Alt+e');expect(a).not_to_be_visible()
    key('Alt+e');expect(a).to_be_visible()
    p.click('#shuffle');expect(a).not_to_be_visible()
    key('Alt+q');expect(a).to_have_text('BD')
    for word in ('C','H₂O','错误','BCEG'):
        p.click('#next');key('Alt+q');expect(a).to_have_text(word)
    print('5 questions + reorder + toggle OK')
    key('Alt+s');p.screenshot(path=h/'settings.png')
    def tab(i):p.click(f'[data-tab="{i}"]')
    tab(1);p.screenshot(path=h/'models.png')
    tab(2)
    with p.expect_download() as f:p.click('#export')
    f.value.save_as(h/'roundtrip.xlsx')
    rows=list(openpyxl.load_workbook(h/'roundtrip.xlsx',read_only=True).active.values)
    assert len(rows)==6 and rows[1][10]=='AC'
    p.on('dialog',lambda d:d.accept())
    p.click('#clear')
    def upload(file):
        p.locator('#file').set_input_files(file)
        expect(p.locator('#preview')).not_to_be_empty()
        print('preview',p.locator('#preview').inner_text()[:80])
    upload(h/'roundtrip.xlsx')
    p.click('#commit');expect(p.locator('.pane h1')).to_contain_text('5 题')
    upload(dist/'学不通-示例题库.xlsx');expect(p.locator('#preview')).to_contain_text('重复 5 题')
    p.click('#skip')
    wb=openpyxl.Workbook();ws=wb.active;ws.append(rows[0][:6]+rows[0][10:]);ws.append(['单选题','1 + 2 = ？','2','3','4','5','B','']);ws.append(['单选题','1 + 2 = ？','2','3','4','5','C',''])
    wb.save(h/'old.xlsx');upload(h/'old.xlsx')
    expect(p.locator('#preview')).to_contain_text('异常 1 题')
    p.click('#commit')
    if len(sys.argv)>1:
        upload(Path(sys.argv[1]));expect(p.locator('#preview')).to_contain_text('可新增')
    tab(4);p.click('#classic');p.click('#minimal')
    p.check('[data-toggle="copy"]');p.check('[data-toggle="showReason"]')
    tab(5);p.click('[data-key="0"]');key('Alt+e');expect(p.locator('#feedback')).to_contain_text('重复')
    key('Alt+j');tab(6);p.check('[data-toggle="history"]');p.click('#save')
    p.evaluate("window.copied='';window.testcopy=1;Object.defineProperty(navigator,'clipboard',{value:{writeText:t=>window.copied=t}})")
    print(p.evaluate("()=>[document.activeElement.tagName,temporaryStore.get('pc1.settings')]"))
    key('Alt+j');expect(a).to_contain_text('BCEG');expect(a).to_contain_text('正因数')
    a.click();assert p.evaluate('window.copied')=='BCEG'
    expect(p.locator('.toast')).to_have_text('已复制答案')
    expect(a).to_be_visible()
    b=a.bounding_box();x=b['x']+12;y=b['y']+15
    p.mouse.move(x,y);p.mouse.down();p.mouse.move(x+85,y+31,steps=4);p.mouse.up()
    assert abs(a.bounding_box()['x']-b['x']-85)<3
    key('Alt+s');tab(6);expect(p.locator('.pane')).to_contain_text('BCEG')
    key('Escape')
    print('xlsx, duplicate, collision, copy, drag, history OK')
    assert not problems,problems
if __name__=="__main__":
    with sync_playwright() as pw:
        b=pw.chromium.launch(channel='msedge',headless=True,args=['--disable-gpu'])
        run(b.new_page(viewport={'width':1280,'height':800}))
        b.close()
