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
      await p.goto(pathToFileURL(__dirname+'/'+(process.argv[2]||'index.html')).href);
      const click = selector=>mobile?p.tap(selector):p.click(selector);
      const act = action=>click(`[data-do="${action}"]`);
      const device=await p.locator('#device').boundingBox();
      assert.ok(device.y>(mobile?50:20));
      await p.fill('#ask','Start another session: Check the dark theme.');
      await act('ui:send');
      assert.equal(await p.inputValue('#linkDraft'),'Check the dark theme.');
      await act('link:cancel');
      await act('ui:examples');
      await act('link:new');
      await act('link:send');
      assert.ok(await p.isDisabled('#linkSend'));
      await act('link:switch');
      await p.fill('#linkDraft','Draft during review');
      await p.waitForSelector('.shared');
      assert.equal(await p.inputValue('#linkDraft'),'Draft during review');
      await p.keyboard.press('Escape');
      await act('link:suggest');
      await act('link:send');
      await act('link:share:1');
      await act('link:switch');
      assert.equal(await p.locator('.peer-note').count(),2);
      await act('link:suggest');
      await act('link:send');
      await act('link:stop');
      await act('link:unlink');
      await act('ui:chats');
      await act('link:open:1');
      assert.match(await p.innerText('.thread'),/Run stopped/);
      await act('ui:chats');
      await act('link:new');
      await act('link:auto');
      await act('link:send');
      await p.waitForSelector('.thread:has-text("hydration cases")',{timeout:6200});
      await act('link:inspect');
      assert.equal((await p.innerText('.sheet pre')).match(/"action": "session.reply"/g).length,2);
      await act('dismiss');
      await act('reset');
      await act('ui:chart:1');
      assert.match(await p.innerText('.donut'),/\$0\.61/);
      await act('ui:pin');
      await act('ui:edit');
      await act('ui:toggle:review');
      await act('ui:preview');
      await act('ui:save');
      await act('ui:commit:project');
      await act('ui:chats');
      await act('ui:chat:1');
      await act('ui:review');
      assert.match(await p.innerText('#piReply'),/three files/);
      await p.fill('#ask','Add swipe to quote');
      await act('ui:send');
      await act('ui:quote');
      assert.match(await p.inputValue('#ask'),/^> The theme/);
      await p.keyboard.press('Escape');
      await act('ui:discard');
      await act('ui:history');
      await act('ui:default');
      await act('ui:commit:chat');
      assert.equal(await p.locator('.meter-pin').count(),0);
      await act('ui:undo');
      assert.equal(await p.locator('.meter-pin').count(),1);
      await act('ui:examples');
      await act('ui:request:2');
      await p.waitForSelector('[data-do="ui:failure"]',{timeout:6500});
      await act('ui:failure');
      await act('ui:retry');
      await p.waitForSelector('#liveTests:has-text("All 24 passed")');
      await act('ui:examples');
      await act('ui:request:4');
      await act('ui:board');
      await act('dash:14');
      await act('dash:point:119');
      assert.match(await p.innerText('#dashMetrics'),/#119/);
      await act('dash:deploy');
      await act('dismiss');
      assert.equal(await p.isDisabled('[data-do="dash:deploy"]'),false);
      await act('dash:deploy');
      await act('ui:approve');
      await p.waitForSelector('.dashboard:has-text("Deployed to staging")');
      await act('v2');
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
      await act('reset');
      await click('#draft');
      await p.keyboard.type('Check');
      await act('expand');
      await p.keyboard.type(' this');
      assert.equal(await p.inputValue('#draft'),'Check this');
      await p.fill('#draft','/review');
      await p.keyboard.press('Enter');
      assert.match(await p.inputValue('#draft'),/^Review the working changes/);
      await p.fill('#draft','');
      await act('mention');
      await act('choose:0');
      assert.equal((await p.inputValue('#draft')).trim(),'src/hooks/useTheme.ts');
      await act('collapse');
      await act('media:images');
      await act('media:toggle:0');
      await act('media:attach');
      await act('queue');
      await act('send');
      await act('cancelPending');
      assert.equal(await p.locator('.media-chips .media-preview').count(),1);
      await act('tree');
      await act('tree:preview:2');
      await act('tree:fork:2');
      assert.match(await p.inputValue('#draft'),/account menu/);
      await act('more');
      await click('.sheet [data-do=library]');
      await act('resource:0');
      await act('use:0');
      assert.match(await p.inputValue('#draft'),/\/skill:accessibility/);
      await p.keyboard.press('Escape');
      await act('context');
      await act('ctx:compact');
      await act('ctx:confirm');
      await p.waitForSelector('.context [role=status]');
      await click('.context .foot [data-do=chat]');
      assert.match(await p.innerText('.usage'),/≈22%/);
      await act('v1');
      await p.frameLocator('#original').locator('.tool').first().waitFor();
      await act('v2');
      assert.match(await p.inputValue('#draft'),/account menu/);
      await act('v3');
      assert.match(await p.inputValue('#ask'),/^> The theme/);
      assert.deepEqual(errors,[]);
      console.log(mobile?'Touch passed':'Desktop passed');
      await p.close();
    }
  } finally {
    await browser.close();
  }
})().catch(error=>{console.error(error);process.exitCode=1});
