// Der Rahmen von MeinPlayer um die Seite. index.html bleibt, wie sie ist: Hier steht nur, was in der App anders sein muss.
// Die Funktionen der Seite stehen frei da und lassen sich darum von hier aus umhüllen.
(() => {
  "use strict";
  const app = window.Android;
  if (!app) return;
  // Eine sehr alte Anzeige versteht das Blatt nicht: Bilder und Buchstaben wären winzig und lägen aneinander. Dann sagt es lieber die App.
  if (!(window.CSS && CSS.supports("aspect-ratio", "1"))) { app.at("alt", ""); return; }

  // --- Die Stimme ---
  // Eine Übung liest entweder ganz die Erzählerin oder ganz das Gerät. Was zu welcher gehört und ob alles aufgenommen ist, weiss die App; von hier kommt nur, wo das Kind gerade ist.
  const FRAME = "rahmen";
  // Die Erklärung entsteht, bevor ihre Seite zu sehen ist. Schon dann zählt die Stimme ihrer Übung und nicht die der Seite davor.
  let ahead = null;
  const within = (id, act) => { const before = ahead; ahead = id; try { return act(); } finally { ahead = before; } };
  for (const id of Object.keys(EXPLAIN)) { const own = EXPLAIN[id]; EXPLAIN[id] = r => within(id, () => own(r)); }
  const intro0 = openIntro;
  openIntro = resume => within(round.id, () => intro0(resume));
  const group = () => ahead || (round && (current === "game" || current === "intro") ? round.id : FRAME);
  const ONES = ["null", "eins", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun", "zehn", "elf", "zwölf", "dreizehn", "vierzehn", "fünfzehn", "sechzehn", "siebzehn", "achtzehn", "neunzehn"];
  const TENS = ["", "", "zwanzig", "dreissig", "vierzig", "fünfzig", "sechzig", "siebzig", "achtzig", "neunzig"];
  const words = n => n < 20 ? ONES[n] : n > 99 ? String(n) : (n % 10 ? (n % 10 === 1 ? "ein" : ONES[n % 10]) + "und" : "") + TENS[Math.floor(n / 10)];
  // Ein kurzer Ausruf klänge allein aufgenommen abgehackt, und mit jeder Antwort zusammen gäbe er sechsmal so viele Aufnahmen.
  const CHEERS = { "Super!": "Super gemacht!", "Genau!": "Genau richtig!", "Richtig!": "Stimmt genau!", "Toll gemacht!": "Toll gemacht!", "Prima!": "Prima gemacht!", "Ja, stimmt!": "Ja, das stimmt!" };
  // So sagt die Erzählerin einen Satz der Seite: Zahlen als Wörter, kein fremder Name, und so geteilt, dass wenige Aufnahmen für alles reichen. Zu sehen ist davon nichts.
  // Jeder Satz, der dabei herauskommen kann, steht in stimme.txt; texte.js schreibt die Liste neu.
  const told = text => {
    if (store.name !== "Sternenkind") text = text.replace(`Hallo ${store.name}!`, () => "Hallo. Schön, dass du da bist.").replace(`Geschafft, ${store.name}!`, () => "Du hast es geschafft!");
    const cheer = PRAISE.find(p => text.startsWith(p + " "));
    if (cheer) text = (CHEERS[cheer] || cheer) + text.slice(cheer.length);
    return text.replace(/ß/g, "ss")
      .replace(/^Einatmen\.$/, "Atme langsam ein.").replace(/^Ausatmen\.$/, "Atme langsam aus.")
      .replace(/(\d+) ist (kleiner|grösser) als (\d+)\./, (_, a, how, b) => `${a} ist ${how}. ${b} ist ${how === "kleiner" ? "grösser" : "kleiner"}.`)
      .replace(/(\d+|Eins) (?:sind|ist) (mehr|weniger) als (\d+)\./, (_, a, how, b) => [[a, how], [b, how === "mehr" ? "weniger" : "mehr"]].map(([n, h]) => `${n} ${n === "1" || n === "Eins" ? "ist" : "sind"} ${h}.`).join(" "))
      .replace(/(\d+) Punkte\. Nimm/, "Da sind $1 Punkte. Nimm").replace("Nimm 1 weg.", "Nimm einen weg.")
      .replace(/(^|! )((?:der|die|das) [A-ZÄÖÜ][a-zäöü]+\.)$/, "$1Das ist $2")
      .replace(/\d+/g, n => words(Number(n)))
      .replace(/(^|[.!?] )([a-zäöü])/g, (_, before, letter) => before + letter.toUpperCase());
  };

  // Hat die Stimme noch gefehlt, als etwas zu sagen war, wird es nachgeholt, sobald sie da ist. Sonst finge ein Satz neu an, wenn die zweite Stimme dazukommt.
  let missed = false;
  // Versagt das Gerät zweimal, kommen die Buchstaben zum Sehen statt zum Hören. Dass die Erzählerin daneben spricht, ändert daran nichts.
  let silent = 0, byDevice = false;
  canSpeak = () => store.settings.voice && app.voice(group()) === "ready";
  byEar = () => canSpeak() && silent < 2;
  // Hängt die App ihren eigenen Satz an, zum Beispiel den Feierabend, wartet die Seite auch ihn noch ab. Die nächste Aufgabe schnitte ihn sonst ab.
  let longer = false;
  window.__longer = () => { longer = true; };
  speak = text => {
    if (!text) return Promise.resolve();
    if (!canSpeak()) { missed = store.settings.voice && app.voice(group()) === "loading"; return Promise.resolve(); }
    missed = longer = false;
    const mine = ++speakId;
    return new Promise(resolve => {
      const finish = () => { delete nativeWaiting[mine]; resolve(); };
      nativeWaiting[mine] = finish;
      // Die App sagt, wie lange die Aufnahmen dauern; beim Gerät weiss es niemand. Dann ist es 0, und wie bisher gilt die Länge des Texts.
      const long = app.read(text, told(text), group(), mine);
      byDevice = long === 0;
      setTimeout(() => { if (longer) setTimeout(finish, 9000); else finish(); }, 2500 + Math.max(text.length * 110, long));
    });
  };
  const voice0 = window.__voice;
  window.__voice = (id, what) => {
    if (byDevice && id === speakId) { if (what === "start") silent = 0; else if (what === "error") silent++; }
    voice0(id, what);
  };
  const ready0 = window.__voiceReady;
  window.__voiceReady = () => { if (missed) { missed = false; ready0(); } else greet(); };

  // --- Bilder, die das Gerät nicht kennt ---
  // Sie kommen aus seiner Schrift. Lama, Zahn und Papagei gibt es erst seit Android 9, den Planeten seit Android 10; davor stünde ein leeres Kästchen da. Dann kommen sie nicht vor.
  // Ein Bild behält seine Farben, egal womit man malt. Das Kästchen nimmt die Farbe des Pinsels an, oder es bleibt leer.
  const painted = (c, colour) => { const p = document.createElement("canvas"); p.width = p.height = 32; const g = p.getContext("2d"); if (!g) return c; g.font = "24px sans-serif"; g.fillStyle = colour; g.fillText(c, 2, 26); return p.toDataURL(); };
  const lacks = ["🦙", "🦷", "🦜", "🪐"].filter(c => painted(c, "red") !== painted(c, "lime") || painted(c, "red") === painted(" ", "red"));
  const without = (list, pic) => { for (let i = list.length; i--;) if (lacks.includes(pic(list[i]))) list.splice(i, 1); };
  const collected = () => lacks.filter(c => store.stickers.includes(c));
  // Auf einem neueren Gerät gesammelt: Der Sticker zählt und bleibt im Spielstand, hier steht ein Stern dafür.
  const foreign = () => collected().forEach(() => $("album").insertAdjacentHTML("afterbegin", '<div class="have">⭐</div>'));
  if (lacks.length) {
    without(WORDS, w => w.pic); without(ANLAUT_WORDS, w => w.pic); without(THEMES.space.things, c => c); without(STICKERS, c => c);
    const track0 = drawTrack;
    if (lacks.includes("🪐")) drawTrack = () => { track0(); $("track").innerHTML = $("track").innerHTML.replace("🪐", "🌟"); };
  }

  // Die laufende Runde geht mit: Beendet das Gerät die Seite im Hintergrund, macht das Kind dort weiter.
  const tell = () => app.at(current === "game" && task && !task.solved ? "aufgabe" : current, round && (current === "game" || current === "intro") ? JSON.stringify(round) : "");
  const evening = () => app.at("abend", round && current === "game" ? JSON.stringify(round) : "");

  // Kinder tippen weiter, wo eben noch die letzte Antwort war, oder gleich zweimal. Auf diesen Seiten liegen dort Knöpfe; darum zählt ein Tipp erst nach einer kurzen Ruhe, und wer weitertippt, verlängert sie. Nach zwei Sekunden zählt er in jedem Fall.
  const CALM = ["home", "done", "break"];
  let calm = 0, latest = 0;
  window.addEventListener("click", e => {
    if (!e.isTrusted || performance.now() >= calm) return;
    e.preventDefault(); e.stopImmediatePropagation(); calm = Math.min(calm + 400, latest);
  }, true);
  // Rutscht der Finger beim Tippen ein wenig, oder ruht anderswo schon ein Daumen, meldet der Browser keinen Klick, und die Antwort bliebe stumm. Darum zählt sie hier beim Loslassen, solange der Finger noch auf ihr ist. Wer daneben loslässt, hat es sich anders überlegt.
  const held = new Map(); let spent = 0;
  window.addEventListener("pointerdown", e => {
    spent = 0; const b = e.pointerType !== "mouse" && e.target.closest("#options button"); if (b) held.set(e.pointerId, b); else held.delete(e.pointerId);
  }, true);
  window.addEventListener("pointercancel", e => { held.delete(e.pointerId); }, true);
  window.addEventListener("pointerup", e => {
    const b = held.get(e.pointerId); held.delete(e.pointerId); if (!b) return;
    const r = b.getBoundingClientRect(); if (e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom) return;
    // Ein Daumen, der noch auf einer anderen Antwort ruht, gibt beim Hochheben keine zweite.
    held.clear(); b.click(); spent = performance.now() + 700;
  }, true);
  // Meldet der Browser denselben Tipp danach auch noch, war er schon.
  window.addEventListener("click", e => { if (!e.isTrusted || !e.detail || performance.now() >= spent) return; spent = 0; e.preventDefault(); e.stopImmediatePropagation(); }, true);

  // In einem kleinen geteilten Fenster passt eine Aufgabe nicht immer ganz hinein. Dann muss sie sich auch rollen lassen, wenn der Finger auf einer Antwort beginnt.
  const rolls = new ResizeObserver(() => { const s = $("s-game"); s.classList.toggle("rolls", s.scrollHeight > s.clientHeight); });
  for (const id of ["s-game", "task", "stage", "options"]) rolls.observe($(id));

  // Die App weiss immer, wo das Kind gerade ist: Der Abend wartet, bis eine Aufgabe fertig ist.
  const show0 = show;
  show = name => {
    if (name !== current) { calm = CALM.includes(name) ? performance.now() + 700 : 0; latest = calm + 1300; }
    show0(name); if (name === "album") foreign(); tell();
  };
  const solved0 = solved;
  solved = () => { const rest = solved0(); tell(); return rest; };

  // Ist es für heute genug, fängt keine neue Aufgabe und keine neue Runde mehr an. Eine fertige Runde bekommt ihren Sticker noch.
  const next0 = nextTask;
  nextTask = lead => {
    if (round.done < round.len && !app.more()) {
      // Eine offen gelassene Aufgabe aus einer früheren Runde darf nach dem Aufwecken nicht unter der neuen stehen.
      if (task && !task.solved) task = null;
      evening(); return;
    }
    next0(lead); tell();
  };
  const start0 = startGame;
  startGame = id => { if (app.more()) start0(id); else evening(); };

  // Nach einem Neustart: Die Sterne dieser Runde sind noch da, die Aufgabe ist eine neue.
  window.__again = kept => {
    if (current !== "home" || !GAMES.some(g => g.id === kept.id) || !(kept.done <= kept.len)) return;
    round = kept;
    if (round.done === 0 && !store.seen.includes(EXPLAIN[round.id](round).key)) openIntro(false);
    else { show("game"); nextTask(); }
  };

  // Kommt das Kind mitten in der Erklärung zurück, hört es sie noch einmal: Lesen kann es sie ja nicht.
  const resume0 = window.__resume;
  window.__resume = () => { resume0(); if (current === "intro") speak(forVoice($("intro-text").textContent)); };

  // Mit einer Tastatur: Verschwindet, worauf der Rahmen steht, geht er auf „Weiter“ oder die erste Antwort und nicht verloren. Nach einem Wort ist das erst bei der nächsten Aufgabe so weit.
  let keys = false;
  window.addEventListener("keydown", () => { keys = true; }, true); window.addEventListener("pointerdown", () => { keys = false; }, true);
  const lost = () => { const e = document.activeElement; return !e || e === document.body || e.disabled || !e.offsetParent; };
  const hold = act => (...a) => {
    act(...a); if (!keys || current !== "game" || !task || !lost()) return;
    const b = !$("btn-next").hidden ? $("btn-next") : task.solved ? null : $("options").querySelector("button:not(:disabled)"); if (b) b.focus();
  };
  nextTask = hold(nextTask); choose = hold(choose); placeLetter = hold(placeLetter); show = hold(show);

  // Der Elternbereich öffnet sich erst, wenn die App nach der PIN gefragt hat.
  const parents0 = openParents;
  openParents = () => {
    if (current !== "parents") { app.parents(); return; }
    parents0();
  };
  window.__parents = () => { parents0(); $("voice-note").hidden = app.voice("") !== "missing"; };
  // Legen die Eltern das Gerät weg, ist der Bereich danach wieder zu: Sonst fände ihn das Kind offen.
  const pause0 = window.__pause;
  window.__pause = () => { pause0(); if (current === "parents") goHome(); };
  // Stimme laden und Fixieren führen aus dem Spiel hinaus. Die Stimme steht bei den Einstellungen von MeinPlayer.
  drawAppPanel = () => { $("app-panel").hidden = true; };
  // Namen gibt es hier keine: Das Spiel sagt zu jedem Kind dasselbe, und nirgends steht einer geschrieben.
  document.querySelector('label[for="set-name"]').hidden = true;

  // Die Leisten des Geräts sind weg; darum braucht die Startseite einen eigenen Weg hinaus.
  const out = document.createElement("button");
  out.type = "button"; out.id = "btn-out"; out.className = "pill-btn"; out.textContent = "Fertig";
  out.addEventListener("click", () => { stopSpeaking(); app.leave(); });
  document.querySelector(".home-foot").prepend(out);
  // Zu viel für eine Zeile auf dem Handy. Die Atempause gibt es weiterhin nach jeder Runde.
  $("btn-break").hidden = true;
  // Auf einem kleinen Handy fehlten sonst wenige Punkte, bis alles auf eine Seite passt.
  const css = document.createElement("style");
  css.textContent = `
    /* Sonst hielte der Browser ein kleines Rutschen für den Anfang des Blätterns und nähme den Finger weg. */
    #options button { touch-action: none; }
    .rolls #options button { touch-action: pan-y; }
    @media (orientation: landscape) and (max-height: 430px) {
      #s-home { gap: 5px; padding-top: 6px; padding-bottom: 6px; }
      #s-home .group { gap: 4px; }
      #s-home .group h2 { font-size: 1.05rem; }
      #s-home .home-head .pill-btn { min-height: 44px; padding-top: 2px; padding-bottom: 2px; }
      #s-home .card { padding-top: 4px; padding-bottom: 5px; gap: 0; }
      #s-home .today { padding-top: 0; padding-bottom: 0; }
      #s-home .home-foot .pill-btn { min-height: 44px; padding-top: 2px; padding-bottom: 2px; }
    }
    @media (orientation: portrait) and (max-width: 480px) and (max-height: 860px) {
      #s-home { gap: 8px; }
      #s-home .today { padding-top: 6px; padding-bottom: 6px; }
      #s-home .home-foot .pill-btn { min-height: 52px; padding: 4px 16px; }
      #s-home .home-foot { gap: 8px; }
      #s-home .parent-btn { font-size: 0.85rem; }
    }`;
  document.head.append(css);
  tell();
})();
