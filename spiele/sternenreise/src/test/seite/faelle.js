// Was die einzelnen Knöpfe und Übungen tun, je Fall mit einer eigenen Seite. pruefe.js spielt sie alle, oder nur einen: node pruefe.js <Ordner> <Bilder> <Fall>
module.exports = ({ browser, chromium, open, several, solve, check, SIZES, out }) => {
  const ALL = { ...SIZES, klein: [320, 568] }, GAMES = ["letters", "anlaut", "read", "build", "count", "compare", "plus", "minus"];
  // So lange nach dem Wechsel der Seite zählt ein Tipp noch nicht, und etwas Reserve.
  const REST = 900;
  const on = async (size, options, act) => { const o = await open(browser, size, { radio: true, ...options }); try { await act(o.page, o); } catch (e) { check(false, `${size}: ${e.stack.slice(0, 600)}`); } finally { check(!o.errors.length, `${size}: ${o.errors}`); await o.ctx.close(); } };
  const middle = async (p, what) => { const b = await p.locator(what).first().boundingBox(); return [b.x + b.width / 2, b.y + b.height / 2]; };
  const tap = async (p, what) => p.touchscreen.tap(...await middle(p, what));
  const where = p => p.evaluate(() => current);
  /** Mitten in eine Aufgabe, ohne Erklärung. */
  const start = (p, id) => p.evaluate(id => { startGame(id); if (current === "intro") { introQuietUntil = 0; leaveIntro(); } task.quietUntil = 0; }, id);
  /** Eine ganze Runde, ohne auf die Stimme zu warten; bei den ersten [wrong] Aufgaben geht der erste Tipp daneben. */
  const playRound = async (p, id, wrong = 0) => { await start(p, id); await p.evaluate(wrong => {
    while (round.done < round.len) {
      const kids = [...document.getElementById("options").children], right = task.options.findIndex(o => o.value === task.correct); task.quietUntil = 0;
      if (round.done < wrong) { kids[(right + 1) % kids.length].click(); task.quietUntil = 0; } kids[right].click(); runId++; if (round.done < round.len) nextTask();
    } finishRound();
  }, wrong); };
  const saved = p => p.evaluate(() => T.save);
  const said = p => p.evaluate(() => T.said.splice(0));

  return {
    // Ein Kind tippt oft weiter, wo eben noch die letzte Antwort war. Der neue Sticker bleibt trotzdem stehen.
    weitertippen: () => several(Object.entries(ALL).flatMap(([name, size]) => GAMES.map(id => [name, size, id])), ([name, size, id]) => on(size, {}, async p => {
      await start(p, id); const at = await p.evaluate(() => { round.done = round.len - 1; const mid = e => { const r = e.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2]; };
        if (!task.build) return mid(document.getElementById("options").children[task.options.findIndex(o => o.value === task.correct)]);
        const free = l => [...document.querySelectorAll("#options .tile")].find(t => !t.classList.contains("used") && (!l || t.textContent === l)); for (const l of task.build.slice(0, -1)) free(l).click(); return mid(free(task.build[task.build.length - 1])); });
      const from = Date.now(); while (Date.now() - from < 3000) { await p.touchscreen.tap(...at); await p.waitForTimeout(250); }
      check(await where(p) === "done", `${name} ${id}: Der Sticker ist weggetippt, zu sehen ist ${await where(p)}`);
    })),

    // Wer immer weitertippt, kommt trotzdem weiter: nicht vor knapp zwei Sekunden, aber dann mit dem nächsten Tipp. Gemessen wird in der Seite.
    ruheEndet: () => several([["done", "#btn-again"], ["home", "#cards-read .card"], ["break", "#s-break [data-home]"]].flatMap(([name, what]) => ["fold-zu", "tablet-quer"].map(size => [name, what, size])), ([name, what, size]) => on(ALL[size], {}, async p => {
      await p.evaluate(name => { store.settings.sound = false; window.addEventListener("pointerdown", () => T.taps.push(performance.now() - T.from), true); const own = show; show = to => { if (to === name) { T.from = performance.now(); T.taps = []; T.gone = 0; } else if (current === name) T.gone = performance.now() - T.from; own(to); }; }, name);
      // Stockt der Rechner, war es kein stetiges Tippen: Dann noch einmal von vorn. Ohne Töne, denn der erste hält einen Rechner ohne Lautsprecher lange auf.
      for (let turn = 1; ; turn++) {
        await start(p, "count"); await p.evaluate(name => { if (name === "done") { round.done = round.len; finishRound(); } else if (name === "home") goHome(); else openBreak(); }, name);
        const at = await middle(p, what), end = Date.now() + 5000; while (Date.now() < end && !await p.evaluate(() => T.gone)) { await p.touchscreen.tap(...at); await p.waitForTimeout(250); }
        const [gone, taps] = await p.evaluate(() => [T.gone, T.taps]); if (taps.some((t, i) => t < 2000 && t - (taps[i - 1] || 0) > 380) && turn < 8) continue;
        const late = (gone ? taps.slice(0, -1) : taps).filter(t => t > 2050), when = `${name} ${size}, getippt nach ${taps.map(t => t | 0)} ms`;
        check(gone, `${when}: Es geht nie weiter`); check(!gone || gone >= 1800, `${when}: schon nach ${gone | 0} ms weg`); check(!late.length, `${when}: Nach zwei Sekunden zählt der Tipp nicht`); break;
      }
    })),

    // Ein Doppeltipp drückt nur einmal. Danach gilt der nächste Tipp wieder.
    doppeltipp: () => several(Object.entries(ALL).flatMap(([name, size]) => [true, false].map(radio => [name, size, radio])), ([name, size, radio]) => on(size, { radio }, async p => {
      const finished = () => p.evaluate(() => { goHome(); store.stickers = []; session.rounds = 0; store.day.rounds = 0; startGame("count"); if (current === "intro") { introQuietUntil = 0; leaveIntro(); } round.done = round.len; round.first = 5; finishRound(); T.left = 0; T.parents = 0; });
      const twice = async (what, there) => { await p.waitForTimeout(REST); const at = await middle(p, what); await p.touchscreen.tap(...at); await p.waitForTimeout(170); await p.touchscreen.tap(...at); await p.waitForTimeout(200);
        check(there.includes(await where(p)) && await p.evaluate(() => !T.left && !T.parents && (current !== "game" || round.done === 0 && task.errors === 0)), `${name}${radio ? " mit Radio" : ""}: Doppeltipp auf ${what} führt zu ${await where(p)}`); };
      const home = () => p.evaluate(() => goHome());
      await finished(); await twice("#btn-other", ["home"]); await finished(); await twice("#btn-again", ["game"]); await finished(); await twice("#btn-done-break", ["break"]); await p.evaluate(() => { goHome(); openBreak(); }); await twice("#s-break [data-home]", ["home"]); await home(); await twice("#btn-album", ["album"]);
      await p.evaluate(() => { goHome(); openAlbum(); }); await twice("#s-album [data-home]", ["home"]); await home(); await p.waitForTimeout(REST); await tap(p, "#cards-read .card"); check(await where(p) === "intro", `${name}: Nach der Ruhe zählt der Tipp nicht`);
    })),

    // Kinder rutschen beim Tippen, und oft ruht ein Daumen am Rand. Die Antwort zählt trotzdem, und zwar genau einmal. Mit echten Berührungen, denn nur so entscheidet der Browser selbst, was ein Klick ist.
    ausrutscher: () => several(["fold-zu", "handy-quer", "tablet-quer", "fold-auf"].flatMap(name => ["build", "count"].map(id => [name, id])), ([name, id]) => on(ALL[name], { seed: 11 }, async (p, o) => {
      const cdp = await o.ctx.newCDPSession(p), send = (type, ...touchPoints) => cdp.send("Input.dispatchTouchEvent", { type, touchPoints });
      /** Die Mitte der richtigen oder einer falschen Antwort, bei einer frischen Aufgabe. */
      const fresh = () => p.evaluate(() => { runId++; round.done = 0; nextTask(); task.quietUntil = 0; const all = [...document.querySelectorAll("#options button")], right = task.build ? all.findIndex(b => b.textContent === task.build[0]) : task.options.findIndex(o => o.value === task.correct), other = all.findIndex((b, i) => i !== right && b.textContent !== all[right].textContent);
        solved = () => { T.solved++; task.solved = true; }; T.solved = T.clicks = 0; for (const b of all) b.addEventListener("click", () => { T.clicks++; }); return [right, other].map(i => { const r = all[i].getBoundingClientRect(); return { x: r.x + r.width / 2, y: r.y + r.height / 2, w: r.width, h: r.height }; }); });
      const at = (q, id, dx = 0, dy = 0) => ({ x: q.x + dx, y: q.y + dy, id }), state = () => p.evaluate(() => [task.build ? task.pos : T.solved, task.errors, T.clicks].join());
      await p.evaluate(() => { store.settings.sound = false; }); await start(p, id);
      for (let i = 0; i < 8; i++) for (const slip of [0, 8, 20]) { const [q] = await fresh(), a = i * Math.PI / 4, dx = Math.cos(a) * slip, dy = Math.sin(a) * slip;
        await send("touchStart", at(q, 1)); for (const k of [.3, .7, 1]) await send("touchMove", at(q, 1, dx * k, dy * k)); await send("touchEnd"); await p.waitForTimeout(120); check(await state() === "1,0,1", `${name} ${id}: um ${slip} gerutscht, Richtung ${i}: ${await state()}`); }
      // Der Daumen ruht in der Ecke, oder auf einer falschen Antwort; danach geht er hoch und gibt selbst keine.
      for (const slip of [0, 15]) for (const where of ["Ecke", "Antwort"]) { const [q, other] = await fresh(), thumb = where === "Ecke" ? { x: 4, y: ALL[name][1] - 4, id: 5 } : at(other, 5);
        await send("touchStart", thumb); await p.waitForTimeout(200); await send("touchStart", thumb, at(q, 6)); await send("touchMove", thumb, at(q, 6, slip, 0)); await send("touchEnd", at(q, 6, slip, 0)); await p.waitForTimeout(60); const first = await state(); await send("touchEnd", thumb); await p.waitForTimeout(120); check(first === "1,0,1" && await state() === "1,0,1", `${name} ${id}: Daumen auf ${where}, um ${slip} gerutscht: ${await state()}`); }
      // Daneben losgelassen zählt nicht.
      { const [q] = await fresh(); await send("touchStart", at(q, 1)); for (const k of [.3, .7, 1]) await send("touchMove", at(q, 1, 0, -(q.h / 2 + 12) * k)); await send("touchEnd"); await p.waitForTimeout(120); check(await state() === "0,0,0", `${name} ${id}: daneben losgelassen: ${await state()}`); }
      // Gleich nach einem Ausrutscher zählen auch die Maus und die Eingabetaste.
      for (const how of ["Maus", "Enter"]) { let [q] = await fresh(); await send("touchStart", at(q, 1)); await send("touchMove", at(q, 1, 20, 0)); await send("touchEnd"); [q] = await fresh(); if (how === "Maus") await p.mouse.click(q.x, q.y); else { await p.evaluate(([x, y]) => document.elementFromPoint(x, y).closest("button").focus(), [q.x, q.y]); await p.keyboard.press("Enter"); } await p.waitForTimeout(60); check(await state() === "1,0,1", `${name} ${id}: ${how} nach einem Ausrutscher: ${await state()}`); }
    })),

    // Passt eine Aufgabe nicht in ein kleines geteiltes Fenster, rollt sie auch, wenn der Finger auf einer Antwort beginnt. Gleitet er dabei weg, ist das keine Antwort; ein Ausrutscher zur Seite aber schon.
    kleinesFenster: () => several([[[411, 440], "plus"], [[411, 220], "count"], [[320, 320], "letters"]], ([size, id]) => on(size, { seed: 11 }, async (p, o) => {
      const cdp = await o.ctx.newCDPSession(p), send = (type, ...touchPoints) => cdp.send("Input.dispatchTouchEvent", { type, touchPoints }), name = size.join("x");
      await p.evaluate(id => { store.settings.sound = false; store.games[id].level = 3; }, id); await start(p, id); await p.waitForTimeout(200);
      const drag = async (dx, dy) => { const q = await p.evaluate(() => { const r = document.querySelector("#options button").getBoundingClientRect(); return { x: r.x + r.width / 2, y: Math.min(r.y + r.height / 2, innerHeight - 12), id: 1 }; }); await send("touchStart", q); for (let i = 1; i <= 8; i++) { await send("touchMove", { ...q, x: q.x + dx * i / 8, y: q.y + dy * i / 8 }); await p.waitForTimeout(16); } await send("touchEnd"); await p.waitForTimeout(200); };
      const look = () => p.evaluate(() => [document.getElementById("s-game").scrollTop, task.errors + (task.solved ? 1 : 0)]);
      check(await p.evaluate(() => { const s = document.getElementById("s-game"); return s.scrollHeight - s.clientHeight > 20; }), `${name} ${id}: Passt ganz hinein, der Fall prüft nichts`);
      await drag(0, -90); let [top, answers] = await look(); check(top > 15 && !answers, `${name} ${id}: Gerollt ${top}, Antworten ${answers}`);
      await p.evaluate(() => { document.getElementById("s-game").scrollTop = 0; task.quietUntil = 0; }); await drag(16, 0); [, answers] = await look(); check(answers === 1, `${name} ${id}: Zur Seite gerutscht, Antworten ${answers}`);
      // Das Fenster wird wieder gross: Dann zählt auch ein Rutschen nach oben.
      await p.setViewportSize({ width: 960, height: 600 }); await p.waitForTimeout(200); check(await p.evaluate(() => getComputedStyle(document.querySelector("#options button")).touchAction) === "none", `${name} ${id}: Rollt noch im grossen Fenster`);
    })),

    // Nach dem Weglegen und nach der Nacht hört das Kind die Erklärung noch einmal, denn lesen kann es sie nicht.
    erklaerungWieder: async () => {
      await on(ALL["fold-zu"], {}, async p => { for (const again of [false, true]) {
        await p.evaluate(again => { goHome(); store.seen = []; if (again) { startGame("count"); introQuietUntil = 0; leaveIntro(); openIntro(true); } else startGame("count"); }, again); await p.waitForTimeout(100); await said(p);
        await p.evaluate(() => { __pause(); __resume(); }); await p.waitForTimeout(100); const heard = await said(p); check(heard.length === 1 && heard[0] === await p.evaluate(() => forVoice(document.getElementById("intro-text").textContent)) && await where(p) === "intro", "Erklärung nach dem Weglegen: " + JSON.stringify(heard));
      } });
      // Eine Runde, die beim Schliessen erst erklärt wurde, kommt zurück und lässt sich genauso wieder anhören.
      await on(ALL["fold-zu"], {}, async p => { await p.evaluate(() => __again({ id: "count", level: 1, len: 5, done: 0, first: 0, recent: [], recorded: false, less: false, flip: false })); const first = (await said(p)).pop(); await p.evaluate(() => { __pause(); __resume(); }); const next = await said(p); check(next.length === 1 && next[0] === first, "Erklärung einer zurückgegebenen Runde: " + JSON.stringify(next)); });
      // Kam die Stimme inzwischen dazu, spricht sie einmal und nicht doppelt.
      await on(ALL["fold-zu"], { voice: "loading" }, async p => { await p.evaluate(() => { startGame("count"); __pause(); __resume(); T.state = "ready"; __voiceReady(); }); check((await said(p)).filter(t => /Zähl|Tippe/.test(t)).length === 1, "Erklärung mit später Stimme nicht genau einmal"); });
      await on(ALL["fold-zu"], { voice: "missing" }, async p => { await p.evaluate(() => { startGame("count"); __pause(); __resume(); }); check(await where(p) === "intro" && !(await said(p)).length, "Erklärung ohne Stimme"); });
    },

    // Zurück und das Haus führen von überall auf die Startseite, und dort redet nichts weiter.
    zurueck: () => on(ALL["handy-hoch"], {}, async p => {
      const pages = { intro: () => { store.seen = []; startGame("count"); }, album: () => openAlbum(), break: () => openBreak(), done: () => { startGame("count"); introQuietUntil = 0; leaveIntro(); round.done = round.len; finishRound(); }, parents: () => __parents(), game: () => { startGame("count"); if (current === "intro") { introQuietUntil = 0; leaveIntro(); } } };
      for (const [name, go] of Object.entries(pages)) for (const house of [false, true]) { if (house && name === "done") continue;
        await p.evaluate(() => goHome()); await p.evaluate(go); check(await where(p) === name, `Zurück: ${name} geht nicht auf`); await p.waitForTimeout(house ? REST : 60);
        if (house) await tap(p, name === "game" ? "#btn-home" : `#s-${name} [data-home]`); else await p.evaluate(() => __back());
        await said(p); await p.waitForTimeout(700); check(await where(p) === "home" && !(await said(p)).length, `Zurück aus ${name}${house ? " über das Haus" : ""}: ${await where(p)}`); }
      await p.evaluate(() => { store.seen = []; startGame("count"); }); await tap(p, "#btn-go"); check(await where(p) === "intro", "Los geht's: Ein Doppeltipp überspringt die Erklärung"); await p.waitForTimeout(700); await tap(p, "#btn-go"); check(await where(p) === "game", "Los geht's geht nicht los");
    }),

    // Jede Übung auf jeder Stufe: 40 Aufgaben, erst zweimal daneben und dann richtig. Was richtig ist, zählt der Test selbst nach.
    uebungen: () => several([true, false].flatMap(voice => GAMES.map(id => [voice, id])), ([voice, id]) => on(ALL["handy-hoch"], { seed: 48, voice: voice ? "ready" : "missing" }, async p => {
      const found = await p.evaluate(async id => {
        const notes = new Set(), $ = x => document.getElementById(x), own = performance.now.bind(performance); let shift = 0; performance.now = () => own() + shift; window.__noSave = true;
        for (const [level, caps] of [[1, false], [2, false], [3, false], [3, true]]) {
          store = freshStore(); store.settings.capsOnly = caps; store.settings.len = 8; store.settings.adapt = false; store.games[id].level = level; startGame(id); shift += 1000; leaveIntro(); const keys = [];
          for (let i = 0; i < 40; i++) {
            const t = task, note = what => notes.add(`${id} ${level}${caps ? " gross" : ""}: ${what} (${t.key})`), last = () => T.said[T.said.length - 1], kids = [...$("options").children]; shift += 1000;
            if (canSpeak() && !last().endsWith(t.say)) note("Aufgabe nicht vorgelesen"); if (/undefined|null|NaN/.test(t.say + t.after + t.text + $("stage").textContent)) note("Unsinn im Text");
            if (keys.slice(-4).includes(t.key) && !(id === "count" && level === 1)) note("dieselbe Aufgabe schon wieder"); keys.push(t.key);
            if (document.querySelectorAll("#track .star").length !== round.done || document.querySelectorAll("#track > *").length !== round.len + 1) note("Sterne stimmen nicht");
            if (t.build) {
              const free = l => [...$("options").querySelectorAll(".tile:not(.used)")].filter(x => x.textContent === l), wrong = () => [...$("options").querySelectorAll(".tile:not(.used)")].find(x => x.textContent !== t.build[t.pos]), slots = () => [...document.querySelectorAll("#options .slot.filled")].map(x => x.textContent).join("");
              const word = WORDS.find(w => w.up === t.build); if (!$("stage").textContent.includes(word.pic) || t.say !== `Schreibe ${word.word}.`) note("falsches Bild");
              for (let n = 0; n < t.build.length; n++) {
                if (n < 2 && wrong()) { const w = wrong(); w.click(); if (!w.classList.contains("wrong") || slots().length !== n || document.querySelector("#options .hint")) note("falscher Buchstabe"); shift += 600; w.click(); const lit = [...document.querySelectorAll("#options .tile.hint")]; if (lit.length !== 1 || lit[0].textContent !== t.build[n]) note("kein Hinweis"); shift += 600; }
                // Gleiche Buchstaben sind vertauschbar, darum immer der letzte.
                const good = free(t.build[n]).pop(); if (!good) { note("Buchstabe fehlt"); break; } good.click(); if (slots() !== t.build.slice(0, n + 1) || document.querySelector("#options .hint")) note("Buchstabe nicht gelegt");
              }
              if ($("options").querySelectorAll(".tile:not(.used)").length !== (level === 3 ? 2 : 0)) note("übrige Buchstaben");
            } else {
              const values = t.options.map(o => o.value), right = values.indexOf(t.correct), dots = q => $("stage").querySelectorAll(q).length, word = w => WORDS.find(x => x.word === w);
              const truth = { letters: () => new RegExp(`(das|großen) ${t.correct}[,?]`).test(t.say) && kids[right].textContent.toUpperCase() === t.correct, anlaut: () => { const w = word(t.key); return w.up[0] === t.correct && $("stage").textContent.includes(w.pic) && !(t.correct === "K" && values.includes("C")); },
                read: () => { const w = word(t.correct); return t.key[0] === "p" ? $("stage").textContent.toUpperCase() === w.up && kids[right].textContent === w.pic : $("stage").textContent === w.pic && kids[right].textContent.toUpperCase() === w.up; },
                count: () => dots(".objs > span") === t.correct, plus: () => dots(".dot-obj") === t.correct, minus: () => dots(".dot-obj:not(.gone)") === t.correct,
                compare: () => { const n = kids.map(k => level === 3 ? Number(k.textContent) : k.querySelectorAll(".objs > span").length); return t.correct === (round.less ? Math.min : Math.max)(...n) && n[0] !== n[1] && (round.less ? /weniger|kleiner/ : /mehr|größer/).test(t.say); } }[id]();
              if (!truth) note("Die Antwort stimmt nicht"); if (new Set(values).size !== values.length || right < 0 || kids.length < 2 || values.filter(v => v === t.correct).length !== 1) note("nicht genau eine richtige Antwort");
              if (t.kind === "num" && values.some(v => v < 0 || v > [5, 10, 20][level - 1])) note("Zahl ausserhalb");
              if (level === 3 && /letters|anlaut|read/.test(id)) { const face = kids.map(k => k.textContent).join("") + $("stage").textContent; if (caps && /[a-zäöü]/.test(face)) note("Kleinbuchstaben trotz GROSS"); if (!caps && id !== "read" && !/[a-z]/.test(kids[0].textContent)) note("nur Grossbuchstaben"); }
              let misses = 0; for (let j = 0; j < kids.length && misses < 2; j++) if (j !== right) {
                kids[j].click(); misses++; const lit = misses === 2 || kids.length === 2; if (!kids[j].disabled || !kids[j].classList.contains("wrong") || t.solved) note("falsche Antwort bleibt wählbar"); if (kids[right].classList.contains("hint") !== lit) note(lit ? "die richtige leuchtet nicht" : "leuchtet zu früh");
                if (canSpeak() && last() !== (lit ? "Schau, die richtige Antwort leuchtet." : "Das war es noch nicht. Versuch es nochmal.")) note("falscher Satz"); if (id === "letters" && !$("stage").querySelector(".big-letter")) note("Buchstabe nicht zu sehen");
                if (id === "minus" || id === "plus") if ($("stage").querySelector(".q").textContent !== "?") note("Lösung schon verraten"); shift += 900; }
              kids[right].click(); if (!kids[right].classList.contains("right")) note("richtige nicht grün"); if (/plus|minus/.test(id) && $("stage").querySelector(".q").textContent !== String(t.correct)) note("Summe fehlt");
            }
            if (!t.solved || round.first !== 0 || document.querySelectorAll("#track .star").length !== round.done || $("track").getAttribute("aria-label") !== `Fortschritt: ${round.done} von 8`) note("nicht gelöst"); if (canSpeak() && !last().endsWith(t.after)) note("Lösung nicht gesagt");
            runId++; if (round.done >= 8) round.done = 0; nextTask();
          }
        } return [...notes];
      }, id); check(!found.length, `Übung${voice ? "" : " ohne Stimme"}: ${found.slice(0, 5).join("; ")}`);
    })),

    karten: () => on(ALL["handy-hoch"], {}, async p => {
      for (const [i, id] of GAMES.entries()) { await p.waitForTimeout(REST); const name = await p.evaluate(i => GAMES[i].name, i); await tap(p, `.card[aria-label^="${name}, Stufe"]`); check(await p.evaluate(([id, name]) => current === "intro" && round.id === id && document.getElementById("intro-title").textContent === name, [id, name]), `Karte ${name} öffnet ${await p.evaluate(() => round && round.id)}`); await p.evaluate(() => __back()); }
      // Fragezeichen mitten im Wort: Der gelegte Buchstabe bleibt.
      await start(p, "build"); await p.evaluate(() => [...document.querySelectorAll("#options .tile")].find(t => t.textContent === task.build[0]).click()); const state = () => p.evaluate(() => JSON.stringify([task.key, task.pos, round.done, document.getElementById("options").innerHTML])); const before = await state(); await said(p);
      await tap(p, "#btn-explain"); await p.waitForTimeout(50); check(await p.textContent("#btn-go") === "Weiterspielen", "Fragezeichen: kein Weiterspielen"); await tap(p, "#btn-intro-again"); await p.waitForTimeout(700); await tap(p, "#btn-go"); await p.waitForTimeout(50); const heard = await said(p); check(await where(p) === "game" && await state() === before, "Fragezeichen: Das Wort ist weg");
      check(heard.length === 3 && heard[0] === heard[1] && /Tippe/.test(heard[0]) && heard[2] === await p.evaluate(() => task.say), "Nochmal anhören: " + JSON.stringify(heard));
      await start(p, "letters"); await said(p); await tap(p, "#stage [data-say]"); await tap(p, "#btn-say"); const say = await said(p), task = await p.evaluate(() => window.eval("task.say")); check(say.length === 2 && say.every(t => t === task), "Lautsprecher: " + JSON.stringify(say));
    }),

    // Drei Runden am Tag, danach ist Schluss. Die Stufe steigt nach zwei guten Runden und sinkt nach einer mühsamen.
    tagesplan: async () => {
      const strip = p => p.evaluate(() => [document.querySelectorAll("#today-stars span:not(.open):not(.more)").length, document.querySelectorAll("#today-stars .open").length, document.getElementById("today-note").textContent].join()), dots = p => p.evaluate(() => document.querySelectorAll('.card[aria-label^="Zählen"] .level .on').length);
      const plan = `{"settings":{"plan":3,"planStop":true}}`;
      await on(ALL["handy-hoch"], { store: plan }, async p => {
        check(await strip(p) === "0,3,Noch 3 Runden", "Plan am Anfang " + await strip(p));
        for (const [wrong, level, stars] of [[0, 1, "1,2,Noch 2 Runden"], [0, 2, "2,1,Noch 1 Runde"], [4, 1, "3,0,Für heute bist du fertig. Morgen geht es weiter."]]) { await playRound(p, "count", wrong); check(await p.isVisible("#btn-again") === (stars[0] !== "3"), "Plan: Nochmal spielen bei " + stars); await p.evaluate(() => goHome()); check(await dots(p) === level && await strip(p) === stars, `Plan: Stufe ${await dots(p)} statt ${level}, ${await strip(p)}`); }
        await p.screenshot({ path: `${out}/plan-fertig.png` }); check(await p.evaluate(() => document.querySelectorAll('.card.off[aria-disabled="true"]').length) === 8, "Plan: Karten nicht blass"); await said(p); await p.waitForTimeout(REST); await tap(p, ".card"); check(await where(p) === "home" && (await said(p)).join() === "Für heute bist du fertig. Morgen geht es weiter.", "Plan: Die Karte erklärt sich nicht");
        await p.evaluate(() => __parents()); await p.click("#btn-extra"); check(await p.textContent("#plan-status") === "Heute geplant: 4 Runden, gespielt: 3.", "Plan: Runde mehr"); await p.evaluate(() => goHome()); check(await strip(p) === "3,1,Noch 1 Runde", "Plan: kein Stern mehr offen"); await p.waitForTimeout(REST); await tap(p, ".card"); check(await where(p) === "intro", "Plan: Die zusätzliche Runde geht nicht auf");
        // Über Nacht liegen geblieben: Beim Wiederkommen ist ein neuer Tag.
        await p.evaluate(() => { goHome(); store.day.date = "2020-01-01"; __pause(); __resume(); }); check(await strip(p) === "0,3,Noch 3 Runden" && await p.evaluate(() => !document.querySelector(".card.off")), "Plan am nächsten Tag " + await strip(p));
      });
      const day = await browser.newPage().then(async q => { const d = await q.evaluate(() => { const t = new Date(); return `${t.getFullYear()}-${String(t.getMonth() + 1).padStart(2, "0")}-${String(t.getDate()).padStart(2, "0")}`; }); await q.close(); return d; });
      await on(ALL["handy-hoch"], { store: `{"settings":{"plan":4},"day":{"date":"${day}","rounds":12}}` }, async p => { check(await strip(p) === "10,0,Für heute geschafft!" && await p.textContent("#today-stars .more") === "+2", "Plan: viele Runden " + await strip(p)); await playRound(p, "count"); check(await p.isVisible("#btn-again") && await p.textContent("#btn-other") === "Zur Übersicht", "Plan ohne Schluss"); });
      await on(ALL["handy-hoch"], { store: `{"settings":{"plan":0,"adapt":false}}` }, async p => { check(!await p.isVisible("#today"), "Ohne Plan steht einer da"); for (let i = 0; i < 2; i++) { await playRound(p, "count"); await p.evaluate(() => goHome()); } check(await dots(p) === 1, "Die Stufe ändert sich, obwohl sie fest ist"); await p.evaluate(() => __parents()); check(await p.isDisabled("#btn-extra"), "Runde mehr ohne Plan"); });
    },

    // Der Abschluss, das Album und die Atempause.
    sticker: async () => {
      await on(ALL["handy-hoch"], {}, async p => { for (const [button, there] of [["#btn-again", "game"], ["#btn-other", "home"], ["#btn-done-break", "break"]]) { await p.evaluate(() => { goHome(); store.day.rounds = 0; }); await playRound(p, "count"); const stars = await p.evaluate(() => store.stars); await p.waitForTimeout(REST); await tap(p, button); check(await where(p) === there && await p.evaluate(s => store.stars === s && (current !== "game" || round.id === "count" && round.done === 0), stars), `Abschluss: ${button} führt zu ${await where(p)}`); }
        await p.evaluate(() => { goHome(); store.day.rounds = 4; }); await playRound(p, "count"); await p.waitForTimeout(REST); check(await p.textContent("#btn-other") === "Zur Übersicht", "Abschluss nach dem Plan"); await tap(p, "#btn-other"); check(await where(p) === "home", "Zur Übersicht"); });
      for (const [n, words] of [[0, "Hier kommen deine Sticker hin."], [1, "Du hast einen Sticker."], [36, "Du hast 36 Sticker."]]) await on(ALL["handy-quer"], {}, async p => {
        await p.evaluate(n => { store.stickers = STICKERS.slice(0, n); goHome(); }, n); await said(p); check(await p.textContent("#album-count") === String(n), "Album: Zahl auf der Startseite"); await p.waitForTimeout(REST); await tap(p, "#btn-album"); await p.waitForTimeout(100); await p.screenshot({ path: `${out}/album-${n}.png` });
        const seen = await p.evaluate(() => { const s = document.getElementById("s-album"); s.scrollTop = 99999; const r = document.querySelector("#album > :last-child").getBoundingClientRect(); return [document.querySelectorAll("#album .have").length, [...document.querySelectorAll("#album .have")].map(e => e.textContent).join() === store.stickers.join(), document.querySelectorAll("#album > *").length, r.bottom <= innerHeight + 1 && r.top >= 0, s.scrollWidth <= s.clientWidth + 1].join(); });
        check(seen === `${n},true,36,true,true` && (await said(p)).join() === words, `Album mit ${n}: ${seen}`); if (n === 36) { await playRound(p, "count"); check(await p.evaluate(() => store.stickers.length === 36 && new Set(store.stickers).size === 36 && /schon alle Sticker/.test(document.getElementById("done-note").textContent)), "Album: mehr als alle Sticker"); }
      });
      // Zwanzigmal so schnell, sonst dauerte es 45 Sekunden.
      await on(ALL["handy-hoch"], { warp: 20 }, async p => { await p.evaluate(() => openBreak()); await said(p); await p.waitForFunction(() => document.getElementById("breath-word").textContent === "Gut gemacht.", null, { timeout: 15000 }); const all = await said(p); check(all.join() === "Einatmen.,Ausatmen.,".repeat(5) + "Gut gemacht.", "Atempause: " + all); await p.waitForTimeout(700); check(!(await said(p)).length && await where(p) === "break", "Atempause hört nicht auf"); });
      await on(ALL["handy-hoch"], {}, async p => { await said(p); await p.evaluate(async () => { openBreak(); await wait(200); goHome(); openBreak(); await wait(900); }); check((await said(p)).join() === "Einatmen.", "Atempause: atmet doppelt"); await p.evaluate(() => goHome()); await p.waitForTimeout(4600); check(!(await said(p)).length, "Atempause: spricht nach dem Weggehen"); });
    },

    // Jede Einstellung mit einem echten Tipp, danach die Seite neu geöffnet: Sie ist noch da und tut, was sie verspricht.
    eltern: async () => {
      const set = async (act, then, first = "") => { let kept; await on(ALL["tablet-quer"], { store: first }, async p => { await p.evaluate(() => __parents()); await act(p); kept = await saved(p); }); await on(ALL["tablet-quer"], { store: kept }, async p => { await p.evaluate(() => { T.tones = 0; const own = tone; tone = (...a) => { T.tones++; own(...a); }; }); await then(p, JSON.parse(kept)); }); };
      const one = async (id, key, then) => { let was; await set(async p => { was = await p.isChecked(id); await p.click(id); }, async (p, s) => { check(s.settings[key] === !was, `Eltern: ${key} nicht gemerkt`); await p.evaluate(() => __parents()); check(await p.isChecked(id) === !was, `Eltern: ${key} steht falsch da`); await p.evaluate(() => goHome()); await said(p); await then(p); }); };
      await one("#set-voice", "voice", async p => { await start(p, "letters"); check(!(await said(p)).length && await p.isVisible("#stage .big-letter") && await p.textContent("#prompt") === "Tippe den gleichen Buchstaben.", "Eltern: Vorlesen aus"); });
      await one("#set-sound", "sound", async p => { await start(p, "count"); await solve(p); check(await p.evaluate(() => T.tones) === 0, "Eltern: Töne trotz aus"); await p.evaluate(() => { store.settings.sound = true; goHome(); }); await start(p, "count"); await solve(p); check(await p.evaluate(() => T.tones) > 0, "Eltern: gar keine Töne"); });
      await one("#set-explain", "explain", async p => { for (let i = 0; i < 2; i++) { await p.evaluate(() => { goHome(); startGame("count"); }); check(await where(p) === "intro", "Eltern: keine Erklärung vor der Runde"); await p.evaluate(() => { introQuietUntil = 0; leaveIntro(); }); } });
      await one("#set-auto", "auto", async p => { await start(p, "count"); await solve(p); await p.waitForTimeout(2500); check(await p.isVisible("#btn-next"), "Eltern: geht von selbst weiter"); await p.evaluate(() => { __pause(); __resume(); }); check(await p.isVisible("#btn-next") && await p.evaluate(() => task.solved && round.done === 1), "Eltern: Weiter nach dem Weglegen"); await tap(p, "#btn-next"); check(await p.evaluate(() => !task.solved && round.done === 1) && !await p.isVisible("#btn-next"), "Eltern: Weiter geht nicht weiter"); });
      await one("#set-caps", "capsOnly", async p => { for (const id of ["letters", "anlaut", "read"]) { await p.evaluate(id => { goHome(); store.games[id].level = 3; }, id); await start(p, id); check(await p.evaluate(() => !/[a-zäöü]/.test(document.getElementById("options").textContent + document.getElementById("stage").textContent)), `Eltern: ${id} mit kleinen Buchstaben`); } });
      // Schluss nach dem Tagesplan: Vor der letzten Runde ist noch alles offen, danach sind die Karten blass und sagen, warum.
      await one("#set-stop", "planStop", async p => { const pale = () => p.evaluate(() => document.querySelectorAll(".card.off").length); for (let i = 0; i < 4; i++) { check(await pale() === 0, `Eltern: Schluss schon nach ${i} Runden`); await playRound(p, "count"); if (i < 3) { check(await p.isVisible("#btn-again"), "Eltern: kein Nochmal vor dem Schluss"); await p.evaluate(() => goHome()); } }
        check(!await p.isVisible("#btn-again"), "Eltern: Nochmal trotz Schluss"); await p.evaluate(() => goHome()); check(await pale() === 8, "Eltern: Karten nach dem Tagesplan nicht blass"); await p.waitForTimeout(REST); await said(p); await tap(p, "#cards-read .card"); check(await where(p) === "home" && (await said(p)).join() === "Für heute bist du fertig. Morgen geht es weiter.", "Eltern: nach dem Tagesplan geht es weiter"); });
      for (const [plan, note] of [["3", "Noch 3 Runden"], ["5", "Noch 5 Runden"], ["0", ""]]) await set(p => p.selectOption("#set-plan", plan), async (p, s) => { check(s.settings.plan === Number(plan), "Eltern: Tagesplan nicht gemerkt"); const day = () => p.evaluate(() => [document.querySelectorAll("#today-stars .open").length, document.getElementById("today-note").textContent].join());
        check(await p.isVisible("#today") === (plan !== "0"), `Eltern: Tagesplan ${plan} auf der Startseite`); if (plan !== "0") { check(await day() === `${plan},${note}`, `Eltern: Tagesplan ${plan}: ${await day()}`); await playRound(p, "count"); await p.evaluate(() => goHome()); check((await day()).startsWith(`${plan - 1},`), `Eltern: Tagesplan ${plan} nach einer Runde: ${await day()}`); }
        await p.evaluate(() => __parents()); check(await p.inputValue("#set-plan") === plan && await p.isDisabled("#set-stop") === (plan === "0"), `Eltern: Tagesplan ${plan} steht falsch da`); });
      await one("#set-slow", "slow", async () => { });
      await one("#set-calm", "calm", async p => { await start(p, "count"); check(await p.evaluate(() => document.documentElement.classList.contains("calm") && ["rocket", "opt"].every(c => { const s = getComputedStyle(document.querySelector("." + c)); return parseFloat(s.animationDuration) < .01 && parseFloat(s.transitionDuration) < .01 || s.animationName === "none" && parseFloat(s.transitionDuration) < .01; })), "Eltern: Es bewegt sich trotzdem etwas"); });
      for (const theme of ["animals", "vehicles", "space", "food"]) await set(p => p.selectOption("#set-theme", theme), async p => check(await p.evaluate(theme => { for (let i = 0; i < 30; i++) { goHome(); startGame("count"); if (current === "intro") { introQuietUntil = 0; leaveIntro(); } if (!THEMES[theme].things.includes(document.querySelector("#stage .objs > span").textContent)) return false; } round.done = round.len; finishRound(); return THEMES[theme].stickers.includes(round.sticker); }, theme), `Eltern: Thema ${theme}`));
      for (const len of ["3", "8"]) await set(p => p.selectOption("#set-len", len), async p => { await playRound(p, "count"); check(await p.evaluate(() => round.done) === Number(len) && await p.evaluate(() => document.getElementById("done-stars").textContent.length) === Number(len), `Eltern: ${len} Aufgaben`); });
      await set(async p => { await p.selectOption("#lvl-plus", "3"); await p.click("#set-adapt"); }, async p => { check(await p.evaluate(() => document.querySelectorAll('.card[aria-label="Plus, Stufe 3"] .level .on').length) === 3, "Eltern: Stufe auf der Karte"); await playRound(p, "plus", 5); check(await p.evaluate(() => round.level === 3 && store.games.plus.level === 3), "Eltern: feste Stufe"); });
      await set(async () => { await Promise.resolve(); }, async p => { await playRound(p, "count", 1); await p.evaluate(() => goHome()); await playRound(p, "count", 2); await p.evaluate(() => __parents()); const all = await p.evaluate(() => [...document.querySelectorAll("#report span")].map(e => e.textContent)); const i = all.indexOf("Zählen"); check(all[i + 1] === "Stufe 1, 2 Runden" && all[i + 2] === "letzte 2 Runden: 70 % sofort richtig" && all[2] === "noch nicht gespielt", "Eltern: Fortschritt " + all.slice(i, i + 3)); }, "{}");
      // Zurücksetzen: Ein einzelner Tipp löscht nichts, auch nicht, wenn man dazwischen hinausgeht.
      await on(ALL["tablet-quer"], { store: `{"stickers":["🦊"],"stars":5,"seen":["count"],"games":{"plus":{"level":3}}}` }, async p => { await p.evaluate(() => { __parents(); saveStore(); }); const before = await saved(p); await p.click("#btn-reset"); check(await saved(p) === before && /Wirklich/.test(await p.textContent("#btn-reset")), "Eltern: ein Tipp löscht schon"); await p.evaluate(() => { goHome(); __parents(); }); await p.click("#btn-reset"); check(await saved(p) === before, "Eltern: Der erste Tipp von vorhin zählt noch"); await p.click("#btn-reset");
        check(await p.evaluate(() => { const a = JSON.parse(T.save), b = freshStore(); return JSON.stringify([a.stickers, a.stars, a.seen, a.games, a.settings]) === JSON.stringify([b.stickers, b.stars, b.seen, b.games, b.settings]); }) && await where(p) === "parents", "Eltern: nicht alles gelöscht"); });
      await on(ALL["tablet-quer"], {}, async p => { const [x, y] = await middle(p, "#btn-parents"); await p.mouse.move(x, y); await p.mouse.down(); await p.waitForTimeout(600); await p.mouse.up(); await p.waitForTimeout(900); check(await p.evaluate(() => T.parents === 0 && current === "home"), "Eltern: kurz gehalten genügt schon"); });
    },

    begruessung: () => on(ALL["handy-hoch"], {}, async p => { const first = await said(p); check(first.length === 1 && first[0].startsWith("Hallo "), "Begrüssung: " + first); await p.evaluate(() => { openAlbum(); goHome(); __pause(); __resume(); __voiceReady(); }); const next = await said(p); check(!next.some(t => t.startsWith("Hallo")), "Zweimal begrüsst: " + next); }),

    // Nur mit Pfeilen und Enter, wie eine Tastatur am Tablet. In der App wandert der Rahmen von selbst; hier muss man es dem Browser sagen.
    tasten: async () => {
      const keys = await chromium.launch({ args: ["--enable-spatial-navigation"] }); try { const o = await open(keys, ALL["tablet-quer"], { seed: 7 }), p = o.page; await p.waitForTimeout(100);
        const here = () => p.evaluate(() => { const e = document.activeElement; return e && e !== document.body ? e.id || e.textContent : ""; });
        /** Läuft mit den Pfeilen dorthin, immer in die Richtung, in der das Ziel liegt. */
        const go = async find => { for (let i = 0; i < 25; i++) { const key = await p.evaluate(find => { const t = window.eval(find), a = document.activeElement; if (a === t) return ""; if (!a || a === document.body) return "ArrowDown"; const x = a.getBoundingClientRect(), y = t.getBoundingClientRect(), dx = y.x + y.width / 2 - x.x - x.width / 2, dy = y.y + y.height / 2 - x.y - x.height / 2; return y.top >= x.bottom - 2 ? "ArrowDown" : y.bottom <= x.top + 2 ? "ArrowUp" : dx > 0 ? "ArrowRight" : "ArrowLeft"; }, find); if (!key) { await p.keyboard.press("Enter"); return true; } await p.keyboard.press(key); } check(false, `Tasten: ${find} nicht erreicht, Rahmen auf ${await here()}`); return false; };
        await go(`document.querySelector('.card[aria-label^="Zählen"]')`); check(await where(p) === "intro", "Tasten: Karte"); await p.waitForTimeout(700); await go(`document.getElementById("btn-go")`); check(await where(p) === "game", "Tasten: Los geht's");
        for (let i = 0; i < 5; i++) { await p.waitForTimeout(500); if (i) check(await p.evaluate(() => document.activeElement.closest("#options") !== null), `Tasten: Bei Aufgabe ${i + 1} ist der Rahmen weg`); if (i === 1) { await go(`document.getElementById("options").children[task.options.findIndex(o => o.value !== task.correct)]`); await p.waitForTimeout(900); check(await p.evaluate(() => task.errors === 1 && document.activeElement.closest("#options") !== null), "Tasten: Nach einer falschen Antwort ist der Rahmen weg"); }
          if (!await go(`document.getElementById("options").children[task.options.findIndex(o => o.value === task.correct)]`)) break; check(await p.evaluate(() => round.done) === i + 1, `Tasten: Aufgabe ${i + 1} nicht gelöst`); await p.waitForTimeout(2100); }
        check(await where(p) === "done", "Tasten: Runde nicht beendet, sondern " + await where(p)); await p.waitForTimeout(REST); await go(`document.getElementById("btn-other")`); check(await where(p) === "home" && !o.errors.length, "Tasten: nicht zurück " + o.errors);
        const inside = () => p.evaluate(() => { const e = document.activeElement; return !!e.closest("#options") && !e.disabled; }), letter = `[...document.querySelectorAll("#options .tile:not(.used)")].find(t => t.textContent === task.build[task.pos])`;
        const word = async () => { const long = await p.evaluate(() => task.build.length); for (let n = 1; n <= long; n++) { if (!await go(letter)) return; check(await p.evaluate(() => task.pos) === n, `Tasten: Buchstabe ${n} nicht gelegt`); if (n < long) check(await inside(), `Tasten: Nach Buchstabe ${n} ist der Rahmen weg`); } };
        // Ein ganzes Wort: Der letzte Buchstabe ist danach gesperrt, und das nächste Wort kommt erst später.
        await start(p, "build"); await p.waitForTimeout(100); await word(); await p.waitForTimeout(2500); check(await p.evaluate(() => round.done === 1 && !task.solved && task.pos === 0) && await inside(), "Tasten: Beim nächsten Wort ist der Rahmen weg, er steht auf " + (await here() || "nichts"));
        // Ohne „geht von selbst weiter“ führt Enter auf „Weiter“ in die nächste Aufgabe, und nach einem Wort steht der Rahmen schon dort.
        await p.evaluate(() => { store.settings.auto = false; goHome(); }); await start(p, "build"); await p.waitForTimeout(100); await word(); check(await here() === "btn-next", "Tasten: Nach dem Wort steht der Rahmen nicht auf Weiter, sondern auf " + (await here() || "nichts")); await go(`document.getElementById("btn-next")`); await p.waitForTimeout(500); check(await p.evaluate(() => round.done === 1 && !task.solved) && await inside(), "Tasten: Nach Weiter ist beim Wort der Rahmen weg");
        await p.evaluate(() => goHome()); await start(p, "count"); await p.waitForTimeout(100); await go(`document.getElementById("options").children[task.options.findIndex(o => o.value === task.correct)]`); await go(`document.getElementById("btn-next")`); await p.waitForTimeout(500); check(await p.evaluate(() => round.done === 1 && !task.solved) && await inside(), "Tasten: Nach Weiter ist der Rahmen weg");
        // Auch wer mitten in der Aufgabe die Erklärung ansieht, findet den Rahmen danach wieder.
        await go(`document.getElementById("btn-explain")`); check(await where(p) === "intro", "Tasten: Fragezeichen"); await p.waitForTimeout(700); await go(`document.getElementById("btn-go")`); await p.waitForTimeout(100); check(await where(p) === "game" && await inside(), "Tasten: Nach der Erklärung ist der Rahmen weg"); check(!o.errors.length, "Tasten: " + o.errors);
      } finally { await keys.close(); }
    },

    // Android 8 und 9 kennen ein paar neuere Bilder nicht. Dann kommen sie in keiner Aufgabe vor, statt als leeres Kästchen dazustehen.
    alteBilder: async () => {
      const LACKS = ["🦙", "🦷", "🦜", "🪐"], look = p => p.evaluate(LACKS => { const found = new Set(), all = () => { const now = document.getElementById("s-" + current).textContent; for (const l of LACKS) if (now.includes(l)) found.add(l); }, wide = { ...freshStore() };
        window.__noSave = true; for (const theme of Object.keys(THEMES)) for (const g of GAMES) for (const level of [1, 2, 3]) { store = mergeStore(wide); store.settings.theme = theme; store.games[g.id].level = level; goHome(); startGame(g.id); all(); introQuietUntil = 0; if (current === "intro") leaveIntro(); for (let i = 0; i < 60; i++) { all(); nextTask(); } }
        store = mergeStore(wide); for (let i = 0; i < 36; i++) { round.recorded = false; round.done = round.len; finishRound(); all(); } const got = store.stickers.length; openAlbum(); all(); return { found: [...found].sort(), got, open: document.querySelectorAll("#album > :not(.have)").length }; }, LACKS);
      await on(ALL["handy-hoch"], { seed: 5 }, async p => { const r = await look(p); check(r.found.length === 4 && r.got === 36 && !r.open, "Neue Bilder: Eines fehlt, obwohl das Gerät es kennt: " + JSON.stringify(r)); });
      await on(ALL["handy-hoch"], { seed: 5, lacks: LACKS }, async p => { const r = await look(p); check(!r.found.length && r.got === 34 && !r.open, "Alte Bilder: " + JSON.stringify(r)); await start(p, "count"); check(await p.evaluate(() => document.querySelector("#track > :last-child").textContent) === "🌟", "Alte Bilder: Ziel der Rakete"); });
      // Nur eines fehlt: Android 9 kennt das Lama schon, den Planeten noch nicht.
      await on(ALL["handy-hoch"], { seed: 5, lacks: ["🪐"] }, async p => { const r = await look(p); check(r.found.length === 3 && r.got === 35, "Android 9: " + JSON.stringify(r)); });
      // Auf einem neueren Gerät gesammelt: Der Sticker zählt weiter und bleibt im Spielstand, zu sehen ist hier ein Stern.
      await on(ALL["handy-hoch"], { lacks: LACKS, store: `{"stickers":["🦊","🦜","🪐"]}` }, async p => { await said(p); await p.evaluate(() => { openAlbum(); saveStore(); }); check(await p.evaluate(() => [...document.querySelectorAll("#album .have")].map(e => e.textContent).join() === "⭐,⭐,🦊" && JSON.parse(T.save).stickers.join() === "🦊,🦜,🪐") && (await said(p)).join() === "Du hast 3 Sticker.", "Alte Bilder: gesammelte Sticker " + await p.evaluate(() => document.getElementById("album").textContent)); await p.screenshot({ path: `${out}/album-alt.png` }); });
    },
  };
};
