// Run with Playwright installed: node smoke.cjs
const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const { pathToFileURL } = require('node:url');

(async () => {
  const browser = await chromium.launch();
  try {
    for (const mobile of [false, true]) {
      const p = await browser.newPage({
        viewport:mobile?{width:390,height:844}:{width:1440,height:900},
        isMobile:mobile, hasTouch:mobile, reducedMotion:'reduce'
      });
      p.setDefaultTimeout(3500);
      const errors=[];
      p.on('pageerror',e=>errors.push(e.message));
      await p.goto(pathToFileURL(__dirname+'/index.html').href);
      const click = selector=>mobile?p.tap(selector):p.click(selector);
      const act = action=>click(`[data-do="${action}"]`);
      const device=await p.locator('#device').boundingBox();
      assert.ok(device.y>(mobile?50:20));
      await click('#draft');
      await click('[data-key="a"]');
      assert.equal(await p.inputValue('#draft'),'a');
      await act('queue');
      await act('send');
      assert.equal(await p.inputValue('#draft'),'');
      await act('cancelPending');
      assert.equal(await p.inputValue('#draft'),'a');
      await p.keyboard.press('Escape');
      await act('review');
      await act('file:0');
      await act('line:0:4:5');
      await act('comment');
      assert.match(await p.inputValue('#draft'),/useTheme.ts:5/);
      await p.keyboard.press('Escape');
      const frame=await p.locator('#screen').boundingBox();
      const x=frame.x+6,y=frame.y+frame.height*.4;
      if(mobile){
        const cdp=await p.context().newCDPSession(p);
        // Decelerate before release so Chromium doesn't suppress the next tap as a fling.
        for(const dx of [0,10,25,65,101,104,105,null]) {
          await p.waitForTimeout(48);
          await cdp.send('Input.dispatchTouchEvent',{
            type:dx===null?'touchEnd':dx?'touchMove':'touchStart',
            touchPoints:dx===null?[]:[{x:x+dx,y}]
          });
        }
      } else {
        await p.mouse.move(x,y);
        await p.mouse.down();
        await p.mouse.move(x+105,y,{steps:6});
        await p.mouse.up();
      }
      await p.waitForSelector('#search');
      await act('session:1');
      await act('deny');
      assert.match(await p.innerText('.thread'),/skipped the push/);
      await act('sessions');
      await act('pair');
      await act('scan');
      await act('confirm');
      await act('session:0');
      assert.match(await p.innerText('.heading'),/devbox/);
      await act('sessions');
      await act('session:1');
      assert.match(await p.innerText('.heading'),/studio-mac/);
      assert.deepEqual(errors,[]);
      console.log(mobile?'Touch passed':'Desktop passed');
      await p.close();
    }
  } finally {
    await browser.close();
  }
})().catch(error=>{console.error(error);process.exitCode=1});
