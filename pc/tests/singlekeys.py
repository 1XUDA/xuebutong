from check import *

with sync_playwright() as pw:
    browser=pw.chromium.launch(channel='msedge',headless=True,args=['--disable-gpu'])
    p=browser.new_page(viewport={'width':1280,'height':720})
    p.set_default_timeout(2800)
    errors=[]
    p.on('pageerror',lambda e:errors.append(str(e)))
    p.add_init_script("""const orig=Element.prototype.attachShadow;
    Element.prototype.attachShadow=function(o){return orig.call(this,{...o,mode:'open'})}""")
    p.goto((dist/'双击体验-学不通.html').as_uri())
    key=p.keyboard.press
    def choose(i,s):
        p.click(f'[data-key="{i}"]')
        key(s)
    def keys():
        return p.locator('[data-key]').all_text_contents()
    def keytab():
        p.click('[data-tab="5"]')
    def configkeys():
        return p.evaluate("JSON.parse(temporaryStore.get('pc1.settings')).keys")
    def save():
        p.click('#save')
        expect(p.locator('.veil')).not_to_be_visible()
    a=p.locator('.answer')
    p.hover('.mark_name')
    key('q')
    expect(a).not_to_be_visible()
    key('Alt+s');keytab()
    assert keys()==['Alt+Q','Alt+W','Alt+E','Alt+S']
    choose(0,'q')
    choose(2,'q')
    expect(p.locator('#feedback')).to_contain_text('重复')
    assert keys()[0]=='Q'
    save()
    assert configkeys()==['Q','Alt+W','Alt+E','Alt+S']
    p.hover('.mark_name')
    key('Alt+q');key('Shift+q');expect(a).not_to_be_visible()
    key('q');expect(a).to_have_text('AC')
    expect(p.locator('h1 [data-demo-key]')).to_have_text('Q')
    key('Alt+e');expect(a).not_to_be_visible()
    print('individual binding, old combo removed, other combos retained, duplicate rejected')
    key('Alt+s');keytab()
    for s,label in [('F8','F8'),('Digit1','1'),('Numpad7','小键盘 7'),('Space','空格'),('ArrowUp','↑'),('Slash','/'),('Shift+x','Shift+X'),('Control+Alt+k','Ctrl+Alt+K')]:
        choose(0,s)
        assert keys()[0]==label,(s,keys())
    choose(0,'Digit1');save()
    p.hover('.mark_name')
    key('1');expect(a).to_have_text('AC')
    print('function keys, numbers, numpad, space, arrow, punctuation, modified keys')
    key('Alt+s');keytab()
    p.click('#singleKeys')
    assert keys()==['Q','W','E','S']
    p.screenshot(path=h/'single-keys.png')
    save()
    assert configkeys()==['Q','W','E','S']
    p.hover('.mark_name')
    key('q');expect(a).to_be_visible()
    p.keyboard.down('e');p.keyboard.down('e');p.keyboard.up('e')
    expect(a).not_to_be_visible()
    key('e');expect(a).to_be_visible()
    key('w');expect(p.locator('.toast')).to_contain_text('本地模式')
    key('s');expect(p.locator('.veil')).to_be_visible()
    expect(p.locator('.callout svg text')).to_have_text('Q')
    key('Escape')
    print('single key preset, repeat ignored, demo hints, screenshot offline guard')
    p.evaluate("""()=>{
        document.body.insertAdjacentHTML('beforeend','<input id="text"><input type="password" id="pass"><textarea id="notes"></textarea><div id="editor" contenteditable="true"></div><div id="custom" tabindex="0" role="textbox"></div><div id="shadow"></div>');
        const root=document.querySelector('#shadow').attachShadow({mode:'open'});root.innerHTML='<input id="inside">';
    }""")
    for selector in ['#text','#pass','#notes','#editor','#custom','#inside']:
        p.focus(selector)
        p.keyboard.type('qwes')
        expect(a).not_to_be_visible()
        expect(p.locator('.veil')).not_to_be_visible()
        expect(p.locator('.toast')).not_to_be_visible()
        if selector not in ('#editor','#custom'):
            expect(p.locator(selector)).to_have_value('qwes')
    p.evaluate('document.activeElement.blur()')
    p.hover('.mark_name')
    key('s');keytab();p.click('#resetKeys');save()
    assert configkeys()==['Alt+Q','Alt+W','Alt+E','Alt+S']
    p.hover('.mark_name')
    key('q');expect(a).not_to_be_visible()
    key('Alt+q');expect(a).to_have_text('AC')
    p.evaluate("""()=>temporaryStore.set('pc1.settings',JSON.stringify({
       keys:['Q','W','E','S'],showSource:true,showModel:true,showQuestion:true,showReason:true,tools:true,copy:true
    }))""")
    p.evaluate("""()=>Object.defineProperty(navigator,'clipboard',{value:{writeText:t=>window.copied=t}})""")
    key('q');expect(a).to_have_text('AC')
    key('s');p.click('[data-tab="4"]')
    toggle=p.locator('[data-toggle="showHints"]')
    expect(toggle).to_be_checked()
    p.check('[data-toggle="showReason"]');p.check('[data-toggle="tools"]')
    toggle.uncheck()
    expect(p.locator('[data-toggle="showReason"]')).to_be_disabled()
    save()
    expect(p.locator('.frame > :visible')).to_have_count(0)
    p.hover('.mark_name');key('q');expect(a).to_have_text('AC')
    expect(p.locator('.frame > :visible')).to_have_count(1)
    a.click();assert p.evaluate('window.copied')=='AC'
    expect(p.locator('.frame > :visible')).to_have_count(1)
    expect(a).to_have_text('AC')
    key('s');p.click('[data-tab="4"]');expect(toggle).not_to_be_checked()
    toggle.check()
    expect(p.locator('[data-toggle="showReason"]')).to_be_checked()
    expect(p.locator('[data-toggle="showReason"]')).to_be_enabled()
    save();expect(p.locator('.toast')).to_have_text('设置已保存')
    p.hover('.mark_name');key('q');expect(a).to_contain_text('行星')
    expect(p.locator('.ans-tools')).to_be_visible()
    key('s');p.click('[data-tab="4"]');toggle.uncheck()
    p.click('#minimal');expect(toggle).to_be_checked()
    key('Escape')
    expect(p.locator('.frame > :visible')).to_have_count(0)
    print('legacy details reset, single keys and copy retained, no copy/save popups')
    print('text/password/textarea/rich text/custom/Shadow DOM typing, reset OK')
    assert not errors,errors
    browser.close()
