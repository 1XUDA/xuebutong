"""跨域测试页只用本地 HTML。验证读取范围和答案失效，不访问真实网站或模型。"""
from check import *

with sync_playwright() as pw:
    browser=pw.chromium.launch(channel='msedge',headless=True,args=['--disable-gpu'])
    page=browser.new_page(viewport={'width':1100,'height':740})
    page.set_default_timeout(1800)
    errors=[]
    page.on('pageerror',lambda e:errors.append(str(e)))
    page.add_init_script("""const origAttach=Element.prototype.attachShadow;
        Element.prototype.attachShadow=function(o){return origAttach.call(this,{...o,mode:'open'})}""")
    page.goto((h/'mock.html').as_uri())
    def load(body):
        page.keyboard.press('Escape')
        page.evaluate("""body=>{
          document.activeElement.blur(); window.getSelection().removeAllRanges();
          document.body.innerHTML=body;
        }""", body)
        page.mouse.move(2,2)
    def ask(where):
        page.locator(where).first.hover()
        page.keyboard.press('Alt+q')
    def check(label,markup,where,expected):
        load(markup)
        ask(where)
        try: expect(page.locator('.answer')).to_have_text(expected)
        except AssertionError:
            print('FAILED',label,page.locator('.answer').all_text_contents())
            raise
        print(label,expected)
    prompt='以下哪些是行星？'
    opts=['地球','月球','太阳','火星']
    choices='<ol>'+''.join(f'<li>{name}</li>' for name in opts)+'</ol>'
    labels=''.join(f'<label><input type="checkbox">{name}</label>' for name in opts)
    phrase=prompt+' A.地球 B.月球 C.太阳 D.火星'
    check('article',f'<article><h3>{prompt}</h3>{choices}</article>','li','AD')
    check('bare list',f'<h2>{prompt}</h2>{choices}<p>旁注</p>','li','AD')
    load(f'<article><h2>{prompt}</h2>{choices}</article><p>旁注</p>')
    page.locator('article').evaluate('e=>window.getSelection().selectAllChildren(e)')
    ask('body > p')
    expect(page.locator('.answer')).to_have_text('AD')
    print('selected whole article AD')
    check('form',f'<form><p>{prompt}</p>{labels}</form>','input','AD')
    check('fieldset',f'<fieldset><legend>{prompt}</legend>{labels}</fieldset>','legend','AD')
    check('inline',f'<p>{phrase}</p>','p','AD')
    check('pre','<pre>'+prompt+'\nＡ．地球\nＢ．月球\nＣ．太阳\nＤ．火星</pre>','pre','AD')
    check('br',f'<div>{prompt}<br>A. 地球<br>B. 月球<br>C. 太阳<br>D. 火星</div>','div','AD')
    check('paragraph','<main><p>水的化学式是什么？</p></main>','p','H₂O')
    check('two articles',f'<main><article><h3>{prompt}</h3>{choices}</article><article><h3>{prompt}</h3>{choices}</article></main>','article:last-child li','AD')
    page.locator('article:last-child li').first.evaluate('e=>e.textContent="新选项"')
    expect(page.locator('.answer')).not_to_be_visible()
    load(f'<section><span id="q">{phrase}</span><span>额外的信息</span></section>')
    page.locator('#q').evaluate('e=>window.getSelection().selectAllChildren(e)')
    ask('section')
    expect(page.locator('.answer')).to_have_text('AD')
    page.locator('#q').evaluate('e=>e.textContent="新题"')
    expect(page.locator('.answer')).not_to_be_visible()
    print('selected range and hover become invalid when target changes')
    load(f'<p>{phrase}</p><input type="password"><div contenteditable="true"></div>')
    for focus in ('input','div'):
        page.locator('body > p').hover()
        page.focus('body > '+focus)
        page.keyboard.press('Alt+q')
        expect(page.locator('.answer')).not_to_be_visible()
        expect(page.locator('.toast')).not_to_be_visible()
    page.evaluate("""()=>{document.activeElement.blur();document.dispatchEvent(new KeyboardEvent('keydown',{altKey:true,code:'KeyQ',key:'q',bubbles:true}))}""")
    expect(page.locator('.answer')).not_to_be_visible()
    assert not errors,errors
    print('input, editable, synthetic event guards passed')
    browser.close()
