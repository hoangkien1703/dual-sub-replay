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
            <p>Sunlight</p><p class="dsr-bilingual-tr">nghiêng</p><a href="/link"><span>Link</span></a>
            <div contenteditable><p>Editing</p></div><button><span>Press</span></button>
            <form><p>Private</p></form><div>月曜日</div></body></html>`}));
        await page.goto('https://novels.example/book/test');
        const hit = selector => page.locator(selector).first().evaluate(el => {
            const range = document.createRange();
            range.selectNodeContents(el);
            const r = range.getBoundingClientRect();
            return window.__linamiTextHit((r.right-2)/innerWidth,(r.y+r.height/2)/innerHeight);
        });
        assert.equal((await hit('p')).text,'Sunlight');
        assert.equal((await hit('p')).lang,'id');
        // The page says Indonesian. Its prose goes along to tell the real language, without translations, links or typed text.
        const near = (await hit('p')).near;
        assert.match(near,/Sunlight/);
        for (const hidden of ['nghiêng','Link','Editing','Press','Private','preventDefault']) assert.ok(!near.includes(hidden),hidden);
        assert.equal((await hit('.dsr-bilingual-tr')).text,'nghiêng');
        assert.equal((await hit('.dsr-bilingual-tr')).translated,true);
        assert.ok((await hit('div:last-of-type')).text.length);
        for (const selector of ['a span','button span','form p','[contenteditable] p']) assert.equal(await hit(selector),null);
        const box=await page.locator('p').first().boundingBox();
        await page.mouse.dblclick(box.x+24,box.y+10);
        assert.equal((await page.evaluate(()=>window.__linamiTextHit(null,null))).text,'Sunlight');
        await page.evaluate(()=>{ getSelection().removeAllRanges(); document.body.insertAdjacentHTML('beforeend','<p id="new">can’t</p>'); });
        assert.equal((await hit('#new')).text,'can’t');
        await page.evaluate(() => {
            document.body.insertAdjacentHTML("beforeend", `
                <p id="phrase" lang="en">Light <b>through</b> the trees</p>
                <p id="linked">Boats rest near the <a href="/harbor">harbor</a> quietly.</p>
                <div><p>First scene.</p><button>7</button><p>Second scene.</p></div>
                <p id="mixed">Before <span contenteditable>Editing</span> after</p>
                <p id="too-long">${"x".repeat(401)}</p>`);
        });
        const selection = selector => page.locator(selector).first().evaluate(el => {
            getSelection().setBaseAndExtent(el.lastChild, el.lastChild.length, el.firstChild, 0);
            return window.__linamiTextHit(null, null);
        });
        const plain = ({near, ...rest}) => { assert.ok(near.length <= 601); return rest; };
        assert.deepEqual(plain(await selection('#phrase')), {text:"Light through the trees",line:"Light through the trees",lang:"en",translated:false});
        // Encyclopedias and news link words inside a sentence, and novel sites put comment buttons between paragraphs.
        const part = (from, to) => page.evaluate(([from, to]) => {
            const find = text => {
                const walk = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
                while (walk.nextNode()) if (walk.currentNode.data.includes(text)) return walk.currentNode;
            };
            const a = find(from), b = find(to);
            getSelection().setBaseAndExtent(a, a.data.indexOf(from), b, b.data.indexOf(to) + to.length);
            return window.__linamiTextHit(null, null);
        }, [from, to]);
        assert.deepEqual(plain(await part('near', 'quietly')), {text:'near the harbor quietly',line:'Boats rest near the harbor quietly.',lang:'id',translated:false});
        assert.equal((await part('near', 'harbor')).text, 'near the harbor');
        assert.match((await part('First', 'scene')).text, /^First scene/);
        assert.match((await part('First', 'Second')).text, /^First scene\.[^]*Second$/);
        assert.equal((await selection('.dsr-bilingual-tr')).translated, true);
        for (const selector of ['#mixed','#too-long','form p','[contenteditable] p']) {
            assert.equal(await selection(selector), null, selector);
        }
        console.log('Web selection fixtures passed');
    } finally { await browser.close(); }
})();
