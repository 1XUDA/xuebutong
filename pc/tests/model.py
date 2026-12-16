from check import *
from playwright.sync_api import sync_playwright
with sync_playwright() as pw:
    browser=pw.chromium.launch(channel='msedge',headless=True,args=['--disable-gpu'])
    p=browser.new_page(viewport={'width':1320,'height':850})
    errs=[]
    p.on('pageerror',lambda e:errs.append(str(e)))
    p.add_init_script("""const orig=Element.prototype.attachShadow; Element.prototype.attachShadow=function(o){return orig.call(this,{...o,mode:'open'})}""")
    p.set_default_timeout(3500)
    p.goto((h/'mock.html').as_uri())
    p.evaluate("""()=>{
        window.calls=[];window.abortCount=0;window.lag=15;window.seq=0;
        const real=CanvasRenderingContext2D.prototype.fillText;
        CanvasRenderingContext2D.prototype.fillText=function(s,...xs){window.testcode=s;real.call(this,s,...xs)};
        window.GM_xmlhttpRequest=o=>{
           const data=o.data?JSON.parse(o.data):null;
           const content=data?.messages?.[0]?.content;
           const image=typeof content==='object';
           calls.push([o.url,data?.model,o.anonymous,o.redirect,typeof content==='string'?content:(image?'image':'list')]);
           let reply={data:[{id:'fixture-alpha'},{id:'fixture-vl'}]};
           if(data){
             const res=image&&content[0].text.includes('四位')?window.testcode:JSON.stringify({answer:data.model==='other'?'B':image?'D':'A',reason:'模型模拟解析'});
             reply={choices:[{message:{content:res}}]};
           }
           const status=window.failModels?.includes(data?.model)?401:200;
           const id=setTimeout(()=>o.onload({status,responseText:JSON.stringify(reply)}),window.lag);
           return {abort(){clearTimeout(id);window.abortCount++}};
        };
        const video=document.createElement('canvas');video.width=960;video.height=540;
        const g=video.getContext('2d');
        Object.defineProperty(navigator,'mediaDevices',{value:{getDisplayMedia:async()=>{
           const media=video.captureStream(20);window.mockTrack=media.getVideoTracks()[0];
           let n=0;const t=setInterval(()=>{g.fillStyle='#ffd';g.fillRect(0,0,960,540);g.fillStyle='#433';g.fillText('example',22,33);if(++n>100)clearInterval(t)},30);return media;
        }}});
    }""")
    def key(s):p.keyboard.press(s)
    def tab(i):p.click(f'[data-tab="{i}"]')
    key('Alt+s');tab(1);p.fill('#api','dummy-test-key')
    expect(p.locator('#total')).to_contain_text('2 个模型')
    p.select_option('#pick-vision','fixture-vl')
    p.click('#test')
    expect(p.locator('#capability')).to_contain_text('已通过')
    p.click('#use');p.click('#save')
    key('Alt+q');a=p.locator('.answer')
    expect(a).to_have_text('AC')
    assert p.evaluate('calls.length')==2
    print('model list, image probe and local priority passed')
    p.click('#next')
    p.locator('.mark_name').evaluate("e=>e.textContent='这是第一个模拟题吗？'")
    key('Alt+q');expect(a).to_have_text('A')
    assert p.evaluate("calls[2][4].includes('第一个模拟题') && !calls[2][4].includes('内置') && calls[2][2] && calls[2][3]==='error'")
    p.evaluate('window.lag=2000')
    key('Alt+q');p.wait_for_function('calls.length===4')
    toast=p.locator('.toast')
    expect(toast).to_contain_text('正在查询')
    assert a.is_hidden()
    key('Escape');p.wait_for_function('window.abortCount===1')
    assert toast.is_hidden() and a.is_hidden()
    print('progress shown and Esc cancellation passed')
    key('Alt+q');p.wait_for_function('calls.length===5')
    p.click('#next');expect(a).to_be_hidden();p.wait_for_function('window.abortCount===2')
    print('fallback and changed page cancellation passed')
    p.evaluate('window.lag=10')
    key('Alt+s');tab(1);p.select_option('#provider','1')
    p.fill('#api','dummy-otherkey');p.fill('#text','other')
    tab(3);p.check('[data-compare="1"]');p.select_option('#mode','2');p.click('#save')
    key('Alt+q');expect(a).to_have_text('A\nB')
    print('parallel models passed')
    p.evaluate("window.failModels=['other']")
    key('Alt+q');expect(a).to_have_text('A')
    expect(toast).to_contain_text('部分模型')
    p.evaluate("window.failModels=['other',calls.at(-2)[1]]")
    key('Alt+q');expect(toast).to_contain_text('401')
    assert a.is_hidden()
    key('Alt+s');tab(4);p.uncheck('[data-toggle="showHints"]');p.click('#save')
    expect(toast).to_be_hidden()
    p.evaluate("window.failModels=['other'];window.lag=500")
    key('Alt+q');p.wait_for_timeout(270)
    assert toast.is_hidden() and a.is_hidden()
    expect(a).to_have_text('A')
    expect(p.locator('.frame > :visible')).to_have_count(1)
    p.evaluate("window.failModels=['other',calls.at(-2)[1]];window.lag=10")
    key('Alt+q');p.wait_for_timeout(180)
    expect(p.locator('.frame > :visible')).to_have_count(0)
    key('Alt+e');expect(a).not_to_be_visible()
    p.evaluate('window.failModels=[]')
    print('partial failure shows only the available answer, all failures silent')
    key('Alt+w');p.locator('.capture canvas').wait_for(state='visible')
    assert p.evaluate('mockTrack.readyState')=='ended'
    before=p.evaluate('calls.length')
    r=p.locator('.capture canvas').bounding_box()
    p.mouse.move(r['x']+15,r['y']+22);p.mouse.down();p.mouse.move(r['x']+300,r['y']+190,steps=6);p.mouse.up()
    assert before==p.evaluate("calls.length")
    p.evaluate('window.lag=600')
    p.click('#send');p.wait_for_function('n=>calls.length===n+1',arg=before)
    assert toast.is_hidden() and a.is_hidden()
    expect(a).to_have_text('D')
    assert toast.is_hidden()
    assert p.evaluate("calls.at(-1)[4]")== 'image'
    print('single frame, stop, crop, explicit send passed')
    p.evaluate("""()=>{navigator.mediaDevices.getDisplayMedia=async()=>{throw new DOMException('test','NotAllowedError')}}""")
    key('Alt+w');p.wait_for_timeout(100)
    expect(p.locator('.frame > :visible')).to_have_count(0)
    print('cancelled screen share is silent')
    assert not errs,errs
    browser.close()
