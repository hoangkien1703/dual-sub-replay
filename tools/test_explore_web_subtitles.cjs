// Run with Node, Playwright and Chromium. All URLs are fulfilled in memory.
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { chromium } = require('playwright');

const source = readFileSync('app/src/github/java/com/kienhoang/dualsubreplay/ui/WebBrowserScripts.kt', 'utf8');
const hook = source.split('internal val WEB_BROWSER_VIDEO_HOOK_SCRIPT')[1].split('"""')[1]
    .replace('$WEB_BROWSER_BRIDGE_NAME', 'DualSubWebBridge').replaceAll("${'$'}", '$');
const script = '[Script Info]\n[Events]\nDialogue: 0,0:00:01.00,0:00:03.00,Default,,0,0,0,,Hello';

(async () => {
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM });
    try {
        const page = await browser.newPage();
        await page.route('**/*', route => {
            const url = new URL(route.request().url());
            if (url.hostname === 'site.test') {
                return route.fulfill({ contentType: 'text/html', body: '<iframe src="https://player.test/"></iframe>' });
            }
            if (url.pathname === '/') return route.fulfill({ contentType: 'text/html', body: '<video></video>' });
            const contentType = url.pathname === '/track' ? 'text/x-ssa' : 'text/plain';
            return route.fulfill({ contentType, body: script });
        });
        await page.addInitScript({ content: `
            window.files = []; window.languages = [];
            window.DualSubWebBridge = {
                onSubtitlePayload: (url, lang, text) => { files.push(text); languages.push(lang); },
                onTextTrackCues: (lang, json, name) => { window.cues = JSON.parse(json); window.trackLanguage = lang; window.trackName = name; },
                onActiveCue: (s, e, text) => window.active = [s, e, text]
            };
            ${hook}
        ` });
        await page.goto('https://site.test/');
        const frame = page.frame({ url: 'https://player.test/' });
        const responses = await frame.evaluate(async () => {
            document.documentElement.lang = 'vi';
            const video = document.querySelector('video');
            video.play = async () => { window.played = true; };
            video.pause = () => { window.played = false; };
            const sprite = { text: 'sprite.webp#xywh=0,0,160,90', startTime: 0, endTime: 5 };
            const cues = [sprite, { text: 'Hello', startTime: 1, endTime: 3 }];
            const track = { kind: 'subtitles', label: 'English', id: '1', language: 'en', mode: 'showing', cues, activeCues: cues };
            Object.defineProperty(document.querySelector('video'), 'textTracks', { value: [track] });
            window.addPart = () => cues.push({ text: 'Later', startTime: 30, endTime: 33 });
            const xhr = new Promise(resolve => {
                const request = new XMLHttpRequest();
                request.open('GET', '/track');
                request.onload = () => resolve(request.responseText);
                request.send();
            });
            return Promise.all([xhr, fetch('/dialogue.ASS?lang=en').then(r => r.text()),
                fetch('/captions').then(r => r.text())]);
        });
        assert.deepEqual(responses, [script, script, script]);
        await frame.waitForFunction(() => files.length === 3 && window.cues && window.active, null, { timeout: 5000 });
        assert.deepEqual(await frame.evaluate(() => files), responses);
        assert.deepEqual(await frame.evaluate(() => window.cues), [{ s: 1000, e: 3000, t: 'Hello' }]);
        assert.deepEqual(await frame.evaluate(() => window.active), [1000, 3000, 'Hello']);
        // A streaming player adds the next part to the same track while the video plays.
        await frame.evaluate(() => window.addPart());
        await frame.waitForFunction(() => window.cues.length === 2, null, { timeout: 5000 });
        assert.deepEqual(await frame.evaluate(() => window.cues[1]), { s: 30000, e: 33000, t: 'Later' });
        assert.equal(await frame.evaluate(() => window.trackLanguage), 'en');
        assert.equal(await frame.evaluate(() => window.trackName), 'subtitles:English:1');
        assert.deepEqual(await frame.evaluate(() => languages), ['', '', '']);
        await page.evaluate(() => window.__dsrSeekVideo(1250));
        await frame.waitForFunction(() => window.played, null, { timeout: 2000 });
        assert.equal(await frame.evaluate(() => document.querySelector('video').currentTime), 1.25);
        await page.evaluate(() => window.__dsrStudyPause(true));
        await frame.waitForFunction(() => !window.played, null, { timeout: 2000 });
        console.log('Embedded fetch, XHR, language metadata, text tracks and replay passed');
    } finally {
        await browser.close();
    }
})();
