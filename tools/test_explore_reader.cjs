// Run with Node, Playwright and Chromium. No network or translation service.
const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const source = require('node:fs').readFileSync('app/src/github/java/com/kienhoang/dualsubreplay/ui/WebBrowserScripts.kt','utf8');
const script = source.split('internal fun readerScript')[1].split('"""')[1]
    .replace('$WEB_BROWSER_BRIDGE_NAME','DualSubWebBridge').replace('__RUN__','42').replace('__MODE__','0').replace('__SCALE__','105');
(async () => {
  const browser = await chromium.launch({executablePath:process.env.CHROMIUM});
  try {
    const page = await browser.newPage();
    await page.setContent('<article><p>First article.</p></article><article><p>Second article.</p></article><div contenteditable><p>Private</p></div><form><div>Secret</div></form><div id="shadow"></div>');
    await page.evaluate(() => {
      document.querySelector('#shadow').attachShadow({mode:'open'}).innerHTML='<p>Shadow</p>';
      window.sent=[];
      window.DualSubWebBridge = {onBilingualBlocks:(run,lang,json)=>sent.push(...JSON.parse(json))};
    });
    await page.evaluate(script);
    await page.waitForFunction(()=>sent.length===3);
    await page.evaluate(()=>document.body.insertAdjacentHTML('afterbegin','<div>New feed entry</div><p>'+'Sentence. '.repeat(170)+'</p>'));
    await page.waitForFunction(()=>sent.length>=6);
    const sent=await page.evaluate(()=>window.sent);
    assert.deepEqual(sent.slice(0,3).map(x=>x.text).sort(),['First article.','Second article.','Shadow']);
    assert(sent.some(x=>x.text==='New feed entry'));
    assert.equal(sent.map(x=>x.text).join('').split('Sentence.').length,171);
    assert.equal(await page.evaluate(()=>__dsrBilingual.apply({'41_1_0':'Stale'})),0);
    assert.equal(await page.evaluate(()=>__dsrBilingual.apply(Object.fromEntries(sent.map(x=>[x.id,'Translation'])))),5);
    await page.evaluate(()=>document.querySelector('article p').textContent='Replacement');
    await page.waitForFunction(()=>sent.some(x=>x.text==='Replacement'));
    assert.equal(await page.locator('article .dsr-bilingual-tr').count(),1);
    await page.evaluate(()=>__dsrBilingual.stop());
    assert.equal(await page.locator('.dsr-bilingual-tr,[data-dsr-id]').count(),0);
    await page.setContent('<p>Always keep this readable.</p>');
    await page.evaluate(()=>{window.sent=[];window.DualSubWebBridge={onBilingualBlocks:(run,lang,json)=>sent.push(...JSON.parse(json))};});
    await page.evaluate(script.replace('const mode = 0;', 'const mode = 1;'));
    await page.waitForFunction(()=>sent.length===1);
    assert(await page.locator('p').isVisible());
    await page.evaluate(()=>__dsrBilingual.apply({[sent[0].id]:'Translated'}));
    assert(await page.locator('p').isHidden());
    await page.evaluate(()=>document.querySelector('.dsr-bilingual-tr').remove());
    await page.locator('p').waitFor({state:'visible'});
    await page.evaluate(()=>__dsrBilingual.stop());
    console.log('Explore reader fixtures passed');
  } finally { await browser.close(); }
})();
