// Sammelt alles, was die Sternenreise sagen kann, ohne Browser: node texte.js [neu]
// Führt die Seite und den Rahmen mit nachgebauten Elementen aus und geht dabei jede Verzweigung des Zufalls einmal durch, statt zu würfeln.
// Mit „neu“ schreibt es stimme.txt für die App, sonst prüft es sie. Danach die Satzliste erneuern, siehe werkzeug/stimme/README.md.
const fs = require("fs"), path = require("path"), vm = require("vm"), crypto = require("crypto");
const PAGE = path.join(__dirname, "../../main/assets/sternenreise"), LIST = path.join(PAGE, "stimme.txt");
const read = f => fs.readFileSync(path.join(PAGE, f), "utf8");

// Buchstaben, Laute und buchstabierte Wörter spricht die Erzählerin nie: Ob sie einen einzelnen Buchstaben richtig sagt, kann keine Spracherkennung prüfen, und ein Kind lernte ihn falsch.
const NARRATOR = ["rahmen", "read", "count", "compare", "plus", "minus"], DEVICE = ["letters", "anlaut", "build"];

const fail = what => { throw new Error(what); };
function change(source, from, to) { if (source.split(from).length !== 2) fail(`Die Seite ist anders gebaut, bitte texte.js anpassen: ${from}`); return source.replace(from, () => to); }

// --- Der Zufall wird der Reihe nach durchgegangen ---
const AGAIN = Symbol("Wiederholung");
let way = [], at = 0;
const choose = n => { if (at > 9) fail("Eine Schleife hängt am Zufall, bitte in texte.js berücksichtigen"); if (at === way.length) way.push([0, n]); if (way[at][1] !== n) fail("Der Zufall hängt an etwas Fremdem"); return way[at++][0]; };
function every(act) {
  way = [];
  do {
    at = 0; try { act(); } catch (e) { if (e !== AGAIN) throw e; }
    while (way.length && way[way.length - 1][0] + 1 === way[way.length - 1][1]) way.pop();
    if (way.length) way[way.length - 1][0]++;
  } while (way.length);
}

// --- Ein Element, das alles mit sich machen lässt und sich merkt, was man hineinschreibt ---
function element() {
  const has = new Map(), on = {};
  const me = new Proxy(function () { }, {
    get(_, k) {
      if (has.has(k)) return has.get(k);
      if (k === Symbol.iterator) return [][Symbol.iterator].bind([]);
      if (k === Symbol.toPrimitive) return () => "";
      if (k === "length") return 0; if (k === "then") return undefined;
      if (k === "addEventListener") return (what, act) => { (on[what] = on[what] || []).push(act); };
      if (k === "fire") return (what, e) => (on[what] || []).forEach(f => f(e || { target: me, detail: 0 }));
      has.set(k, element()); return has.get(k);
    },
    set(_, k, v) { has.set(k, v); return true; },
    apply: () => me
  });
  return me;
}

/** Nur das Skript zählt: Wer Farben oder Abstände ändert, braucht keine neue Liste. */
const script = html => html.slice(html.indexOf("<script>") + 8, html.lastIndexOf("</script>"));

function collect() {
  const html = read("index.html"); let page = script(html);
  if (page.includes("<script")) fail("Die Seite hat mehr als ein Skript");
  page = change(page, "const rand = (min, max) => min + Math.floor(Math.random() * (max - min + 1));", "const rand = (min, max) => min + __choose(max - min + 1);");
  // Verwirft eine Aufgabe ihre Zahlen, wählt sie nur neu, und das ergibt nichts Neues.
  page = change(page, "while (Math.abs(a - b) < minGap);", "while (Math.abs(a - b) < minGap && __retry());");
  if (page.split("Math.random").length !== 3) fail("Neuer Zufall in der Seite, bitte in texte.js berücksichtigen");
  // Hier kennt das Gerät jedes Bild: Fehlt eines, sagt die Seite nur weniger.
  // Jede Stelle, an der die Seite spricht, bekommt eine Nummer. Bleibt eine stumm, fehlt hier ein Weg dorthin.
  const places = []; page = page.replace(/(?<![\w.])speak\((?!text\) \{)/g, (_, i) => { places.push(page.slice(0, i).split("\n").length + html.slice(0, html.indexOf("<script>")).split("\n").length - 1); return `(__place(${places.length - 1}), speak)(`; });
  const heard = new Set(), texts = {}, ids = {}, made = [], timers = [], beats = new Map(); let clock = 0;
  const T = { state: "ready", save: "", device: new Set(), more: true };
  const world = {
    __choose: choose, __retry: () => { throw AGAIN; }, __place: i => heard.add(i), console, T, made, CSS: { supports: () => true },
    performance: { now: () => clock += 10000 },
    setTimeout: act => { timers.push(act); return timers.length; }, clearTimeout() { }, setInterval: act => { beats.set(beats.size + 1, act); return beats.size; }, clearInterval: id => beats.delete(id),
    addEventListener() { }, ResizeObserver: class { observe() { } },
    document: { documentElement: element(), head: element(), hidden: false, addEventListener() { }, getElementById: id => ids[id] = ids[id] || element(), querySelector: () => element(), querySelectorAll: () => [], createElement: what => { const e = element(); if (what !== "canvas") { made.push(e); return e; } let drawn; e.getContext = () => ({ fillText: c => { drawn = c; } }); e.toDataURL = () => drawn; return e; } },
    Android: {
      load: () => T.save, save() { }, voiceState: () => "loading", voice: g => T.device.has(g) && T.state !== "ready" ? T.state : "ready", more: () => T.more, at() { }, parents() { }, leave() { }, stopSpeaking() { },
      speak: () => fail("An der Stimme vorbei"), read(text, told, group) { const g = texts[group] = texts[group] || new Map(); g.set(told, text); return 0; }
    }
  };
  world.window = world; vm.createContext(world);
  const run = (code, name) => vm.runInContext(code, world, { filename: name });
  run(page, "index.html"); run(read("rahmen.js"), "rahmen.js");
  // Gemischt wird nur, was zu sehen ist, und auch die Zählbilder nennt kein Satz.
  run("THEMES.mix.things.length = 1; shuffle = l => l.slice(); sample = (l, n, not = []) => l.filter(x => !not.includes(x)).slice(0, n); var __run = f => f();", "zufall");
  const go = f => run("__run", "ruf")(vm.runInContext(`(${f})`, world));
  const flush = () => { while (timers.length) timers.shift()(); };

  const games = run("GAMES.map(g => g.id)");
  for (const id of games) {
    if (!NARRATOR.includes(id) && !DEVICE.includes(id)) fail(`Wer liest „${id}“ vor? Bitte in texte.js entscheiden`);
    for (const level of [1, 2, 3]) for (const caps of [false, true]) for (const less of [false, true]) for (const flip of [false, true]) {
      const start = `store = freshStore(); store.settings.capsOnly = ${caps}; round = { id: "${id}", level: ${level}, len: 9, done: 0, first: 0, recent: [], recorded: false, less: ${less}, flip: ${flip} };`;
      // Die Erklärung beim allerersten Mal, später, und wenn die Stimme erst danach bereit ist.
      for (const seen of ["[]", "['x']"]) { go(`() => { ${start} store.seen = ${seen}; openIntro(false); document.getElementById("btn-intro-again").fire("click"); }`); T.device.add(id); T.state = "loading"; go(`() => { ${start} store.seen = ${seen}; openIntro(false); T.state = "ready"; __voiceReady(); }`); T.device.clear(); }
      for (const auto of [true, false]) every(() => go(`() => { ${start} store.settings.auto = ${auto}; beginRound(); task.wrong = task.options && task.options.find(o => o.value !== task.correct).value;
        if (task.options) for (let i = 0; i < 2; i++) { const b = document.createElement("button"); b.disabled = false; choose(b, task.wrong); }
        solved(); }`));
      timers.length = 0; made.length = 0;
    }
    // Dieselben Sätze auf allen anderen Wegen: nochmals anhören, die Erklärung zwischendurch, nach dem Weglegen, nach einem Neustart.
    for (const what of ['document.getElementById("btn-say").fire("click")', 'document.getElementById("stage").fire("click")', 'openIntro(true); leaveIntro()', '__pause(); __resume()', 'T.state = "loading"; T.device.add(round.id); speak(task.say); T.state = "ready"; __voiceReady(); T.device.clear()', '{ const kept = round; goHome(); __again({ ...kept, recent: [] }); }'])
      every(() => go(`() => { store = freshStore(); store.seen = [EXPLAIN["${id}"]({ level: 1 }).key]; round = { id: "${id}", level: 1, len: 9, done: 0, first: 0, recent: [], recorded: false, less: false, flip: false }; beginRound(); ${what}; }`));
    timers.length = 0;
  }
  // Start, Abschluss und der Plan für heute, auch wenn die Eltern noch Runden dazugeben und wenn ein früherer Stand einen Namen enthält.
  for (const name of ["Sternenkind", "Nelja"]) for (const plan of [0, 3, 4, 5, 6]) for (const stop of [false, true]) for (let extra = 0; extra <= (plan ? 20 : 0); extra++) for (let rounds = 0; rounds <= plan + extra + 1; rounds++) {
    const day = `store = freshStore(); store.name = "${name}"; Object.assign(store.settings, { plan: ${plan}, planStop: ${stop} }); store.day = { date: todayKey(), rounds: ${rounds}, extra: ${extra} };`;
    go(`() => { ${day} greeted = false; made.length = 0; goHome(); greet(); if (planStopped()) made[0].fire("click"); }`);
    for (const up of [false, true]) for (const fresh of [false, true]) go(`() => { ${day} round = { id: "count", level: 1, len: 5, done: 5, recorded: true, levelUp: ${up}, newSticker: ${fresh}, sticker: "" }; finishRound(); }`);
  }
  for (let n = 0; n <= run("STICKERS.length"); n++) go(`() => { store = freshStore(); store.stickers = STICKERS.slice(0, ${n}); openAlbum(); }`);
  go("() => openBreak()"); flush(); for (let i = 0; beats.size; i++) { if (i > 50) fail("Die Atempause hört nicht auf"); for (const b of [...beats.values()]) b(); }

  places.forEach((line, i) => { if (!heard.has(i)) fail(`Zeile ${line} der Seite spricht, aber texte.js kommt nicht dorthin`); });
  return texts;
}

/** Für die Erzählerin zählt nur jeder Satz einmal. Wie units() in der App hängt ein kurzer Satz (unter 12 Zeichen) am Nachbarn; darum bleibt jeder Text ganz stehen, in dem einer vorkommt. */
const SHORT = 12;
function few(all) {
  const known = new Set(), out = [];
  for (const t of [...all].sort((a, b) => a.length - b.length || (a < b ? -1 : 1))) { const s = t.split(/(?<=[.!?]) +/); if (s.some(x => x.length < SHORT) || s.some(x => !known.has(x))) out.push(t); s.forEach(x => known.add(x)); }
  return out.sort();
}

const texts = collect(), out = [`# Was die Erzählerin in der Sternenreise vorliest, je Übung. Entsteht aus der Seite, nie von Hand ändern: node spiele/sternenreise/src/test/seite/texte.js neu`, `# Seite ${crypto.createHash("sha1").update(script(read("index.html"))).update(read("rahmen.js")).digest("hex")}`];
for (const g of Object.keys(texts)) if (!NARRATOR.includes(g) && !DEVICE.includes(g)) fail(`Unbekannte Übung ${g}`);
for (const g of NARRATOR) {
  const told = [...texts[g].keys()];
  // Ein einzelner Buchstabe, eine Ziffer oder ein leerer Platz darf der Erzählerin nie in die Hände fallen.
  for (const t of told) if (/\d|ß|undefined|(^|[^\p{L}])\p{L}(?=[^\p{L}]|$)|[^\p{L} .,!?:]/u.test(t) || !/^\p{Lu}.*[.!?]$/u.test(t) || t.includes("Nelja")) fail(`Das soll die Erzählerin nicht lesen: ${t}`);
  const list = few(told); out.push(`[${g}]`, ...list); console.log(`${g}: ${told.length} Texte, ${list.length} in der Liste`);
}
for (const g of DEVICE) console.log(`${g}: ${texts[g].size} Texte, immer vom Gerät`);
if (process.argv[2] === "alle") console.log(JSON.stringify(Object.fromEntries(Object.entries(texts).map(([g, m]) => [g, [...m]]))));
const fresh = out.join("\n") + "\n";
if (process.argv[2] === "neu") fs.writeFileSync(LIST, fresh);
else if (!fs.existsSync(LIST) || fs.readFileSync(LIST, "utf8") !== fresh) { console.error("Die Seite sagt etwas anderes, als in stimme.txt steht: node spiele/sternenreise/src/test/seite/texte.js neu"); process.exit(1); }
