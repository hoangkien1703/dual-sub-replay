// Offline mobile DOM fixtures. No site traffic or translation calls.
const { chromium } = require("playwright");
const assert = require("node:assert/strict");
const source = require("node:fs").readFileSync("app/src/github/java/com/kienhoang/dualsubreplay/ui/NovelChapter.kt", "utf8");
const chapter = source.split('"""')[1];

(async () => {
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM });
    try {
        const page = await browser.newPage({ viewport: { width: 390, height: 844 }, isMobile: true });
        const base = "https://novels.example/story/";
        await page.route("**/*", route => route.fulfill({
            contentType: "text/html",
            body: `<html lang="id"><body><nav>Navigation</nav>
              <article><p>Title</p><p>The sun came up.</p><p>They went home.</p>
              <p hidden>Secret</p><p contenteditable>Private</p><form><p>Account</p></form></article>
              <a href="https://elsewhere.invalid/" rel="next">Next chapter</a>
              <a href="chapter-1" rel="prev">Back</a><a href="chapter-3">Next chapter</a></body></html>`,
        }));
        await page.goto(base + "chapter-2");
        const result = await page.evaluate(chapter);
        assert.deepEqual(result.lines, ["Title", "The sun came up.", "They went home."]);
        assert.equal(result.next, base + "chapter-3");
        assert.equal(result.prev, base + "chapter-1");
        console.log("Novel chapter fixtures passed");
    } finally {
        await browser.close();
    }
})();
