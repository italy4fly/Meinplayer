// Spielt die Seite im Browser durch, so wie sie in der App ausgeliefert wird: node pruefe.js <Ordner von PagesTest> <Bilder> [Fall]
// Die Brücke ist nachgebaut, das Netz ist zu. Jede Anfrage nach draussen ist ein Fehler. Was die einzelnen Knöpfe und Übungen tun, steht in faelle.js; [Fall] spielt nur einen davon.
const { chromium } = require("playwright"); const fs = require("fs"), path = require("path");
const dir = process.argv[2], out = process.argv[3]; fs.mkdirSync(out, { recursive: true });
const MIME = { html: "text/html", css: "text/css", js: "text/javascript", ttf: "font/ttf", woff2: "font/woff2" };
const headers = JSON.parse(fs.readFileSync(path.join(dir, "kopf.json"), "utf8"));
const SIZES = { "handy-hoch": [360, 800], "handy-quer": [800, 360], "tablet-hoch": [800, 1280], "tablet-quer": [960, 600], "fold-zu": [411, 923], "fold-auf": [841, 701], "fold-auf-hoch": [701, 841], "fast-quadrat-hoch": [836, 852], "fast-quadrat-quer": [852, 836] };
let bad = 0; const check = (ok, what) => { if (!ok) { bad++; console.log("FEHLER " + what); } };

async function open(browser, size, { store = "", voice = "ready", narrator = [], old = false, seed = 0, warp = 1, lacks = [], radio = false } = {}) {
  const ctx = await browser.newContext({ viewport: { width: size[0], height: size[1] }, deviceScaleFactor: 1.5, hasTouch: true, serviceWorkers: "block" });
  const page = await ctx.newPage(); const outside = [], errors = [];
  await ctx.route("**/*", r => {
    const u = new URL(r.request().url()); const f = path.join(dir, u.pathname);
    if (u.host !== "sternenreise.invalid" || !fs.existsSync(f)) { if (!u.pathname.endsWith("favicon.ico")) outside.push(u.href); return r.abort(); }
    r.fulfill({ body: fs.readFileSync(f), contentType: MIME[f.split(".").pop()], headers });
  });
  page.on("pageerror", e => errors.push(String(e))); page.on("console", m => { if (m.type() === "error" && !/favicon/.test(m.text() + m.location().url)) errors.push(m.text()); });
  await page.addInitScript(([saved, state, narrator, old, seed, warp, lacks]) => {
    if (old) CSS.supports = () => false;
    // Mit festem Anfang würfelt jeder Lauf dasselbe, und mit [warp] läuft die Uhr der Seite schneller.
    if (seed) Math.random = () => { let t = seed += 0x6D2B79F5; t = Math.imul(t ^ t >>> 15, t | 1); t ^= t + Math.imul(t ^ t >>> 7, t | 61); return ((t ^ t >>> 14) >>> 0) / 4294967296; };
    if (warp > 1) { const st = window.setTimeout.bind(window), si = window.setInterval.bind(window), now = performance.now.bind(performance); window.setTimeout = (f, ms, ...a) => st(f, (ms || 0) / warp, ...a); window.setInterval = (f, ms, ...a) => si(f, ms / warp, ...a); performance.now = () => now() * warp; }
    // Ein altes Gerät: Statt des Bilds malt es das Kästchen für ein Zeichen, das es nicht kennt.
    if (lacks.length) { const own = CanvasRenderingContext2D.prototype.fillText; CanvasRenderingContext2D.prototype.fillText = function (text, ...a) { own.call(this, lacks.includes(text) ? "\u{1FAFF}" : text, ...a); }; }
    window.T = { save: saved, at: [], more: true, parents: 0, left: 0, said: [], read: [], state, narrator, report: "" };
    // Wie in der App: Ein Speicher je App gehörte allen Kindern zusammen, darum gibt es ihn nicht.
    Object.defineProperty(window, "localStorage", { get() { throw new Error("aus"); } });
    window.Android = {
      load: () => T.save, save: s => { T.save = s; }, voiceState: () => document.readyState === "complete" ? T.state : "loading", voice: g => T.narrator.includes(g) ? "ready" : T.state, at: (w, r) => { T.at.push(w); T.round = r; }, more: () => T.more, parents: () => { T.parents++; }, leave: () => { T.left++; }, stopSpeaking() { },
      speak() { throw new Error("am Rahmen vorbei gesprochen"); },
      // Die Erzählerin braucht hier für jeden Satz 40 ms, das Gerät 30; T.mute stellt es stumm.
      read(text, told, group, id) { const hers = T.narrator.includes(group); T.said.push(text); T.read.push([group, hers, hers ? told : text]); setTimeout(() => { if (!hers && T.mute) return __voice(id, "error"); __voice(id, "start"); setTimeout(() => __voice(id, "end"), 30); }, 5); return hers ? 40 : 0; }, report: l => { T.report = l; }
    };
  }, [store, voice, narrator, old, seed, warp, lacks]);
  await page.goto("https://sternenreise.invalid/index.html"); await page.evaluate(radio => { document.fonts.ready; if (radio) document.body.classList.add("radio", "sender"); __voiceReady(); }, radio);
  return { page, ctx, outside, errors, last: () => page.evaluate(() => T.at[T.at.length - 1]) };
}
const solve = p => p.evaluate(() => {
  if (task.build) for (const l of task.build) [...document.querySelectorAll(".tile")].find(t => !t.classList.contains("used") && t.textContent === l).click();
  else document.getElementById("options").children[task.options.findIndex(o => o.value === task.correct)].click();
});

/** Mehrere Seiten zugleich, aber nie so viele, dass die Uhr ins Stocken kommt. */
const several = async (jobs, act) => { const left = [...jobs]; await Promise.all(Array.from({ length: 4 }, async () => { while (left.length) await act(left.shift()); })); };

(async () => {
  const browser = await chromium.launch();
  const cases = require("./faelle.js")({ browser, chromium, open, several, solve, check, SIZES, out }), only = process.argv[4];
  if (only && !cases[only]) { console.log("Diese Fälle gibt es: " + Object.keys(cases).join(", ")); process.exit(1); }
  for (const [name, run] of Object.entries(cases)) if (!only || only === name) { const t = Date.now(), before = bad; await run(); console.log(`${name}: ${bad === before ? "gut" : "FEHLER"}, ${Math.round((Date.now() - t) / 1000)} s`); }
  if (only) { await browser.close(); process.exit(bad ? 1 : 0); }
  await several(Object.entries(SIZES), async ([name, size]) => {
    const o = await open(browser, size);
    const p = o.page; await p.waitForTimeout(150); await p.screenshot({ path: `${out}/${name}-1-start.png` });
    // Alles, worauf man tippt, ist ganz da und gross genug.
    const small = await p.evaluate(() => [...document.querySelectorAll("#s-home button")].filter(b => !b.hidden).map(b => [b.id || b.textContent, b.getBoundingClientRect()]).filter(([, r]) => r.height < 44 || r.width < 44 || r.left < 0 || r.right > innerWidth + 1).map(([n, r]) => `${n} ${r.width | 0}x${r.height | 0}`));
    check(!small.length, `${name}: zu klein oder draussen: ${small}`);
    check(await p.evaluate(() => { const s = document.getElementById("s-home"); return s.scrollHeight <= s.clientHeight + 1 && document.scrollingElement.scrollHeight <= innerHeight + 1; }), `${name}: Startseite passt nicht ganz hin`);
    await p.evaluate(() => startGame("plus")); await p.waitForTimeout(700); await p.screenshot({ path: `${out}/${name}-2-erklaerung.png` });
    await p.click("#btn-go"); await p.waitForTimeout(500); check(await o.last() === "aufgabe", `${name}: Aufgabe nicht gemeldet`); await p.screenshot({ path: `${out}/${name}-3-aufgabe.png` });
    check(await p.evaluate(() => { const s = document.getElementById("s-game"); return s.scrollWidth <= s.clientWidth + 1; }), `${name}: Aufgabe zu breit`);
    await p.evaluate(() => { runId++; round.done = round.len - 1; }); await solve(p); await p.waitForTimeout(3200); check(await o.last() === "done", `${name}: Abschluss nicht gemeldet`); await p.screenshot({ path: `${out}/${name}-4-geschafft.png` });
    await p.evaluate(() => { __back(); __parents(); }); await p.waitForTimeout(100); await p.screenshot({ path: `${out}/${name}-5-eltern.png` });
    await p.evaluate(() => { const e = document.createElement("script"); e.src = "selftest.js"; document.body.append(e); }); await p.waitForFunction(() => T.report, null, { timeout: 120000 });
    const report = await p.evaluate(() => T.report); console.log(name, report.slice(0, 700)); check(report.startsWith("OK"), `${name}: Selbsttest`);
    check(!o.outside.length, `${name}: nach draussen ${o.outside}`); check(!o.errors.length, `${name}: ${o.errors}`); await o.ctx.close();
  });

  // Mit dem Radio: Unten links liegen zwei Knöpfe der App, auf der Startseite und hochkant nebeneinander, quer neben der Aufgabe übereinander. Darunter ist nichts, und jede Aufgabe passt trotzdem.
  await several(Object.entries(SIZES), async ([name, size]) => {
    const o = await open(browser, size), p = o.page; await p.evaluate(() => document.body.classList.add("radio", "sender"));
    const clear = async where => { await p.waitForTimeout(150); const hit = await p.evaluate(home => {
      const long = 12 + 72 + 10 + 72, one = 12 + 72, slim = innerWidth > innerHeight && !home, w = slim ? one : long, h = innerHeight - (slim ? long : one);
      let mark = document.getElementById("probe"); if (!mark) { mark = document.createElement("div"); mark.id = "probe"; document.body.append(mark); } mark.style.cssText = `position:fixed;z-index:9;left:12px;bottom:12px;width:${w - 12}px;height:${innerHeight - 12 - h}px;background:#e8604c99;border-radius:36px;pointer-events:none`;
      return [...document.querySelectorAll(`#s-${current} button, #s-${current} p, #stage, #options`)].filter(b => b.offsetParent && b.textContent + b.innerHTML).filter(b => { const foot = document.querySelector(".home-foot").getBoundingClientRect(), r = b.getBoundingClientRect(); return r.width && r.left < w - 1 && r.bottom > h + 1 && !(home && !b.closest(".home-foot") && r.top < foot.top); }).map(b => b.id || b.className || b.textContent); }, where === "Start");
      check(!hit.length, `${name} ${where}: unter dem Radio: ${hit}`); await p.screenshot({ path: `${out}/${name}-radio-${where}.png` }); };
    await clear("Start"); await p.evaluate(() => startGame("plus")); await p.waitForTimeout(700); await clear("Erklärung"); await p.click("#btn-go"); await p.waitForTimeout(400); await clear("Aufgabe");
    check(await p.evaluate(() => { const s = document.getElementById("s-game"); return s.scrollWidth <= s.clientWidth + 1; }), `${name}: Aufgabe mit Radio zu breit`);
    // Dasselbe für jede Übung, denn die Antworten liegen überall anders. Die Erklärung kommt nur beim ersten Mal.
    const begin = async id => { await p.evaluate(id => { goHome(); startGame(id); }, id); await p.waitForTimeout(700); if (await p.isVisible("#btn-go")) { await p.click("#btn-go"); await p.waitForTimeout(400); } };
    for (const id of await p.evaluate(() => GAMES.map(g => g.id))) { await begin(id); await clear(`Aufgabe-${id}`); }
    await begin("plus");
    await p.evaluate(() => { runId++; round.done = round.len - 1; }); await solve(p); await p.waitForTimeout(3200); await clear("Geschafft"); await p.evaluate(() => __back());
    await p.evaluate(() => { const e = document.createElement("script"); e.src = "selftest.js"; document.body.append(e); }); await p.waitForFunction(() => T.report, null, { timeout: 120000 });
    const report = await p.evaluate(() => T.report); console.log(name, "mit Radio", report.slice(0, 700)); check(report.startsWith("OK"), `${name}: Selbsttest mit Radio`); await o.ctx.close();
  });

  // Aufklappen und Drehen mitten in der Aufgabe: Es bleibt dieselbe Aufgabe mit denselben Antworten.
  { const o = await open(browser, SIZES["fold-zu"]), p = o.page; await p.evaluate(() => startGame("build")); await p.waitForTimeout(700); await p.click("#btn-go"); await p.waitForTimeout(500);
    await p.evaluate(() => [...document.querySelectorAll(".tile")].find(t => t.textContent === task.build[0]).click());
    const what = () => p.evaluate(() => JSON.stringify([task.key, task.pos, round, document.getElementById("options").innerHTML])); const before = await what();
    for (const s of ["fold-auf", "fold-auf-hoch", "fold-zu"]) { await p.setViewportSize({ width: SIZES[s][0], height: SIZES[s][1] }); await p.waitForTimeout(200); check(await what() === before, "Aufklappen: Aufgabe verloren"); await p.screenshot({ path: `${out}/klappen-${s}.png` }); } await o.ctx.close(); }

  // Abend: Die laufende Aufgabe darf fertig werden, danach kommt keine neue. Gibt es wieder Zeit, geht dieselbe Runde weiter.
  { const o = await open(browser, SIZES["tablet-quer"]), p = o.page; await p.evaluate(() => startGame("count")); await p.waitForTimeout(700); await p.click("#btn-go"); await p.waitForTimeout(500);
    await p.evaluate(() => { T.more = false; }); await solve(p); await p.waitForTimeout(2600); check(await o.last() === "abend", "Abend: nicht angehalten"); check(await p.evaluate(() => round.done) === 1, "Abend: Runde weg");
    await p.evaluate(() => { __pause(); T.more = true; __resume(); }); await p.waitForTimeout(100); check(await o.last() === "aufgabe" && await p.evaluate(() => round.done) === 1, "Morgen: geht nicht weiter");
    await p.evaluate(() => { __back(); T.more = false; }); await p.waitForTimeout(800); await p.click(".card"); check(await o.last() === "abend", "Abend: neue Runde begonnen");
    // Eine fertige Runde bekommt auch am Abend noch ihren Sticker.
    await p.evaluate(() => { T.more = true; startGame("count"); if (current === "intro") { introQuietUntil = 0; leaveIntro(); } round.done = round.len - 1; task.quietUntil = 0; T.more = false; }); await solve(p); await p.waitForTimeout(2800); check(await o.last() === "done", "Abend: kein Sticker"); await o.ctx.close(); }

  // Neustart mitten in der Runde: Die Sterne sind noch da, und zu Ende bekommt sie ihren Sticker.
  { let o = await open(browser, SIZES["handy-hoch"]), p = o.page; await p.evaluate(() => startGame("compare")); await p.waitForTimeout(700); await p.click("#btn-go"); await p.waitForTimeout(500); await solve(p); await p.waitForTimeout(2600);
    const kept = await p.evaluate(() => T.round), saved = await p.evaluate(() => T.save); check(JSON.parse(kept || "{}").done === 1, "Neustart: Runde nicht gemeldet"); await o.ctx.close();
    o = await open(browser, SIZES["handy-hoch"], { store: saved }); p = o.page; await p.evaluate(k => __again(JSON.parse(k)), kept); await p.waitForTimeout(600); check(await p.evaluate(() => current === "game" && round.id === "compare" && round.done === 1 && !task.solved), "Neustart: geht nicht weiter");
    for (let i = 1; i < 5; i++) { await solve(p); await p.waitForTimeout(2600); } check(await p.evaluate(() => current === "done" && store.stickers.length === 1 && T.round === ""), "Neustart: kein Sticker"); await p.evaluate(() => { __back(); __again({ id: "gibt es nicht", done: 1, len: 5 }); }); check(await o.last() === "home" && !o.errors.length, "Neustart: Unsinn schadet " + o.errors); await o.ctx.close(); }

  // Geht das Kind gleich nach der letzten Aufgabe weg, ist die Runde schon verbucht: Beim nächsten Start kommt der Abschluss, aber kein zweiter Sticker.
  { let o = await open(browser, SIZES["handy-hoch"]), p = o.page; await p.evaluate(() => { startGame("count"); introQuietUntil = 0; leaveIntro(); round.done = round.len - 1; task.quietUntil = 0; }); await solve(p); const [kept, saved] = await p.evaluate(() => [T.round, T.save]); check(JSON.parse(kept || "{}").recorded === true, "Verbucht: nicht gemeldet"); await o.ctx.close();
    o = await open(browser, SIZES["handy-hoch"], { store: saved }); p = o.page; await p.evaluate(k => __again(JSON.parse(k)), kept); await p.waitForTimeout(200); check(await p.evaluate(() => current === "done" && store.stickers.length === 1 && store.stars === 5 && T.round === ""), "Verbucht: doppelt gezählt"); check(!o.errors.length, "Verbucht: " + o.errors); await o.ctx.close(); }

  // Eine Aufgabe, die das Kind offen verlassen hat, steht nach dem Aufwecken nicht unter einer neuen Runde.
  { const o = await open(browser, SIZES["handy-hoch"]), p = o.page; await p.evaluate(() => { startGame("count"); introQuietUntil = 0; leaveIntro(); __back(); startGame("plus"); T.more = false; introQuietUntil = 0; leaveIntro(); }); check(await o.last() === "abend", "Aufwecken: nicht angehalten");
    await p.evaluate(() => { __pause(); T.more = true; __resume(); }); await p.waitForTimeout(100); check(await p.evaluate(() => /\+/.test(task.key + task.text + document.getElementById("stage").textContent) && T.said[T.said.length - 1] === task.say), "Aufwecken: falsche Aufgabe"); check(!o.errors.length, "Aufwecken: " + o.errors); await o.ctx.close(); }

  // Zwei Stimmen: Die Erzählerin begrüsst und liest das Rechnen, das Gerät kommt später dazu und liest die Buchstaben. Kein Satz fängt dabei neu an.
  { const o = await open(browser, SIZES["handy-hoch"], { voice: "loading", narrator: ["rahmen", "plus"] }), p = o.page; const read = () => p.evaluate(() => T.read.splice(0));
    let r = await read(); check(r.length === 1 && r[0][1] && r[0][2] === "Hallo Sternenkind! Heute sind es noch vier Runden. Was möchtest du spielen?", "Stimme: Begrüssung " + JSON.stringify(r));
    await p.evaluate(() => { startGame("plus"); introQuietUntil = 0; leaveIntro(); }); r = await read(); check(r.length === 2 && r.every(x => x[0] === "plus" && x[1]) && !/\d/.test(r[1][2]), "Stimme: Plus " + JSON.stringify(r));
    await p.evaluate(() => { __voiceReady(); T.state = "ready"; __voiceReady(); }); check(!(await read()).length, "Stimme: Der Satz fing neu an");
    await p.evaluate(() => { goHome(); T.state = "loading"; startGame("letters"); introQuietUntil = 0; leaveIntro(); }); check(!(await read()).length && await p.evaluate(() => /gleichen/.test(task.text)), "Stimme: sprach, bevor sie bereit war");
    await p.evaluate(() => { T.state = "ready"; __voiceReady(); }); r = await read(); check(r.length === 1 && !r[0][1] && r[0][0] === "letters", "Stimme: nicht nachgeholt " + JSON.stringify(r));
    // Bleibt das Gerät zweimal stumm, stehen die Buchstaben zum Sehen da, auch wenn die Erzählerin dazwischen spricht.
    await p.evaluate(async () => { T.mute = true; for (let i = 0; i < 2; i++) { goHome(); openAlbum(); await wait(60); startGame("letters"); await wait(60); } }); check(await p.evaluate(() => byEar() === false && canSpeak()), "Stimme: stummes Gerät nicht bemerkt");
    await p.evaluate(async () => { goHome(); openAlbum(); await wait(60); startGame("letters"); }); check(await p.evaluate(() => /gleichen/.test(task.text)), "Stimme: stummes Gerät vergessen"); check(!o.errors.length, "Stimme: " + o.errors); await o.ctx.close(); }

  // Ein langer Satz der Erzählerin wird nie von der Zeitgrenze der Seite überholt.
  { const o = await open(browser, SIZES["handy-hoch"], { narrator: ["rahmen", "count"] }), p = o.page; const took = await p.evaluate(async () => { Android.read = (t, n, g, id) => { __voice(id, "start"); setTimeout(() => __voice(id, "end"), 4000); return 4000; }; const t = performance.now(); await speak("Kurz."); return performance.now() - t; });
    check(took > 3900 && took < 4500, "Stimme: überholt nach " + took); await o.ctx.close(); }

  // Die Erklärung richtet sich schon auf der Startseite nach der Stimme der Übung: Ohne Stimme des Geräts sind die Buchstaben zu sehen, auch wenn die Erzählerin begrüsst.
  { const o = await open(browser, SIZES["handy-hoch"], { voice: "missing", narrator: ["rahmen"] }), p = o.page; const first = await p.evaluate(() => { startGame("letters"); return [document.getElementById("intro-text").textContent, document.getElementById("btn-intro-again").hidden]; });
    check(first[0] === "Du siehst einen Buchstaben. Tippe unten auf den gleichen Buchstaben." && first[1], "Erklärung ohne Stimme: " + first); check(await p.evaluate(() => { introQuietUntil = 0; leaveIntro(); goHome(); startGame("letters"); return current; }) === "game", "Erklärung kommt jedes Mal wieder"); await o.ctx.close(); }

  // Sagt die App nach dem Satz der Seite noch den Feierabend an, schneidet die nächste Aufgabe ihn nicht ab. Kommt gar kein Ende, geht es trotzdem weiter.
  { const o = await open(browser, SIZES["handy-hoch"], { narrator: ["rahmen", "count"] }), p = o.page; const took = await p.evaluate(async () => { const out = []; for (const end of [6000, 60000]) { Android.read = (t, n, g, id) => { __voice(id, "start"); setTimeout(() => window.__longer && __longer(), 500); setTimeout(() => __voice(id, "end"), end); return 900; }; const t = performance.now(); await speak("Kurz."); out.push(performance.now() - t); } return out; });
    check(took[0] > 5900 && took[0] < 6500 && took[1] > 11000 && took[1] < 13500, "Feierabend: abgeschnitten nach " + took); await o.ctx.close(); }

  // Eine sehr alte Anzeige: Die Seite sagt es der App und fängt gar nicht erst an.
  { const o = await open(browser, SIZES["handy-hoch"], { old: true }); check(await o.last() === "alt", "alte Anzeige nicht gemeldet"); await o.ctx.close(); }

  // Eltern: Nur die App öffnet den Bereich, auch nach dem Halten, mit der Tastatur und nach dem Zurücksetzen. Kein Weg hinaus, kein Name.
  { const o = await open(browser, SIZES["tablet-quer"]), p = o.page; const b = await p.locator("#btn-parents").boundingBox(); await p.mouse.move(b.x + 20, b.y + 20); await p.mouse.down(); await p.waitForTimeout(1400); await p.mouse.up();
    check(await p.evaluate(() => T.parents === 1 && current === "home"), "Eltern: ohne PIN offen"); await p.focus("#btn-parents"); await p.keyboard.press("Enter"); check(await p.evaluate(() => T.parents === 2 && current === "home"), "Eltern: Tastatur");
    await p.evaluate(() => { __parents(); __pause(); }); check(await o.last() === "home", "Eltern: nach dem Weglegen noch offen"); await p.evaluate(() => __parents()); check(await o.last() === "parents", "Eltern: nicht gemeldet"); for (const id of ["#set-name", "#btn-pin", "#btn-voice-install", "#app-version"]) check(!await p.isVisible(id), "Eltern: " + id + " sichtbar");
    await p.click("#btn-reset"); await p.click("#btn-reset"); check(await p.evaluate(() => current === "parents" && T.parents === 2), "Eltern: Zurücksetzen fragt noch einmal"); await p.evaluate(() => __back()); await p.waitForTimeout(800); await p.click("#btn-out"); check(await p.evaluate(() => T.left === 1), "Fertig geht nicht hinaus"); await o.ctx.close(); }

  // Spielstand: kommt wieder, beschädigter schadet nicht, und nichts bleibt für ein anderes Kind liegen.
  { let o = await open(browser, SIZES["tablet-quer"]); await o.page.evaluate(() => { store.stickers = ["🦊"]; store.games.plus.level = 3; saveStore(); }); const saved = await o.page.evaluate(() => T.save); check(!/localStorage/.test(o.errors), "Speicher"); await o.ctx.close();
    o = await open(browser, SIZES["tablet-quer"], { store: saved }); check(await o.page.evaluate(() => store.stickers.length === 1 && store.games.plus.level === 3), "Spielstand nicht wieder da"); await o.ctx.close();
    for (const s of ["", "Unsinn", "[]", '{"games":{"plus":5},"stickers":{},"day":{"date":7}}', '{"games":null,"settings":{"len":-1}}']) { o = await open(browser, SIZES["tablet-quer"], { store: s, voice: "missing" }); check(await o.page.evaluate(() => current === "home" && store.stickers.length === 0 && store.settings.len === 5) && !o.errors.length, "beschädigt: " + s + o.errors); await o.ctx.close(); } }
  await browser.close(); console.log(bad ? `${bad} Fehler` : "Alles gut"); process.exit(bad ? 1 : 0);
})();
