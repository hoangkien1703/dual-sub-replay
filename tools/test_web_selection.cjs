const assert = require("node:assert/strict");
const { chromium } = require("playwright");
const source = require("node:fs").readFileSync("app/src/github/java/com/kienhoang/dualsubreplay/ui/WebSelectionScripts.kt","utf8");
const script = source.split('"""')[1];
(async () => {
    const browser = await chromium.launch({executablePath: process.env.CHROMIUM});
    try {
        const page = await browser.newPage({viewport:{width:400,height:720}});
        await page.addInitScript(script);
        await page.route("**/*", route => route.fulfill({contentType:"text/html",body:`
            <html lang="id"><head><meta charset="utf-8"><style>*{user-select:none!important;font:20px sans-serif}</style></head>
            <body><script>for(const type of ['selectstart','copy']) window.addEventListener(type,e=>e.preventDefault());</script>
            <script type="application/json" id="__NEXT_DATA__">{"props":{"initialProps":{"pageProps":{"data":{"initChapterServer":{"bookInfo":{"languageName":"en"}}}}}}}</script>
            <p>Sunlight</p><p class="dsr-bilingual-tr">nghiêng</p><a href="/link"><span>Link</span></a>
            <div contenteditable><p>Editing</p></div><button><span>Press</span></button>
            <form><p>Private</p></form><div>月曜日</div></body></html>`}));
        await page.goto('https://m.webnovel.com/id/book/test');
        const hit = selector => page.locator(selector).first().evaluate(el => {
            const range = document.createRange();
            range.selectNodeContents(el);
            const r = range.getBoundingClientRect();
            return window.__linamiTextHit((r.right-2)/innerWidth,(r.y+r.height/2)/innerHeight);
        });
        assert.equal((await hit('p')).text,'Sunlight');
        assert.equal((await hit('p')).lang,'en');
        assert.equal((await hit('.dsr-bilingual-tr')).text,'nghiêng');
        assert.equal((await hit('.dsr-bilingual-tr')).translated,true);
        assert.ok((await hit('div:last-of-type')).text.length);
        for (const selector of ['a span','button span','form p','[contenteditable] p']) assert.equal(await hit(selector),null);
        const box=await page.locator('p').first().boundingBox();
        await page.mouse.dblclick(box.x+24,box.y+10);
        assert.equal((await page.evaluate(()=>window.__linamiTextHit(null,null))).text,'Sunlight');
        await page.evaluate(()=>{ getSelection().removeAllRanges(); document.body.insertAdjacentHTML('beforeend','<p id="new">can’t</p>'); });
        assert.equal((await hit('#new')).text,'can’t');
        console.log('Web selection fixtures passed');
    } finally { await browser.close(); }
})();
