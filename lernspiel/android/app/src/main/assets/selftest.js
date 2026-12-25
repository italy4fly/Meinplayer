// Gerätetest: spielt jedes Spiel auf jeder Stufe einmal durch und meldet das Ergebnis über Android.report().
// Wird nur geladen, wenn die App mit "--ez selftest true" gestartet wird. Der Spielstand bleibt unberührt.
(async () => {
  const problems = [];
  const note = text => problems.push(text);
  window.addEventListener("error", e => note("JS-Fehler: " + e.message));
  const pause = ms => new Promise(r => setTimeout(r, ms));
  const saved = JSON.stringify(store);
  window.__noSave = true;

  try {
    await document.fonts.ready;
    if (!document.fonts.check('700 20px "Andika"')) note("Schrift Andika fehlt");
    if (!document.fonts.check('700 20px "Baloo 2"')) note("Schrift Baloo 2 fehlt");
    if (!window.Android) note("Android-Brücke fehlt");

    store.settings.auto = true;
    store.settings.explain = false;
    store.settings.len = 3;
    store.settings.plan = 0;
    const overflow = name => {
      const s = document.getElementById("s-" + name);
      if (s.scrollWidth > s.clientWidth + 1) note(name + ": zu breit um " + (s.scrollWidth - s.clientWidth));
      return s.scrollHeight - s.clientHeight;
    };
    goHome();
    if (overflow("home") > 1) note("home: zu hoch um " + overflow("home"));

    let rounds = 0;
    for (const g of GAMES) {
      for (const level of [1, 2, 3]) {
        goHome();
        store.games[g.id].level = level;
        store.seen = [];
        startGame(g.id);
        if (current !== "intro") { note(g.id + level + ": keine Erklärung"); continue; }
        if (overflow("intro") > 1) note(g.id + level + ": Erklärung zu hoch um " + overflow("intro"));
        await pause(650);
        document.getElementById("btn-go").click();
        for (let i = 0; i < 3; i++) {
          await pause(500);
          if (current !== "game") { note(g.id + level + ": nicht im Spiel, sondern " + current); break; }
          if (overflow("game") > 1) note(g.id + level + ": Aufgabe zu hoch um " + overflow("game"));
          if (task.build) {
            for (const letter of task.build) {
              const tile = [...document.querySelectorAll(".tile")].find(t => !t.classList.contains("used") && t.textContent === letter);
              if (!tile) { note(g.id + level + ": Buchstabe " + letter + " fehlt"); break; }
              tile.click();
            }
          } else {
            const index = task.options.findIndex(o => o.value === task.correct);
            document.getElementById("options").children[index].click();
          }
          // weiter geht es von selbst; hier nicht auf die Stimme warten
          runId++; stopSpeaking();
          if (round.done >= round.len) finishRound(); else nextTask();
        }
        await pause(100);
        if (current !== "done") note(g.id + level + ": Runde nicht beendet, Bildschirm " + current);
        else if (overflow("done") > 1) note(g.id + level + ": Abschluss zu hoch um " + overflow("done"));
        rounds++;
      }
    }

    // Stimme: Ein Satz muss beginnen und enden, wenn eine deutsche Stimme da ist.
    let voice = window.Android ? Android.voiceState() : "none";
    for (let i = 0; i < 20 && voice === "loading"; i++) { await pause(500); voice = Android.voiceState(); }
    let spoken = "nicht geprüft";
    if (voice === "ready") {
      store.settings.voice = true;
      heard = false;
      const t0 = performance.now();
      await speak("Hallo.");
      const took = Math.round(performance.now() - t0);
      spoken = heard ? "gesprochen in " + took + " ms" : "kein Start gemeldet";
      if (!heard) note("Stimme meldet keinen Start");
      // speak() gibt nach 2500 ms + 110 ms je Zeichen von selbst auf: Dann kam kein Ende an.
      if (took >= 2500 + 6 * 110 - 100) note("Stimme meldet kein Ende");
      if (voiceFailures > 0) note("Stimme meldet Fehler");
    }

    // Speicher: schreiben und wieder lesen.
    window.__noSave = false;
    store = mergeStore(JSON.parse(saved));
    saveStore();
    if (window.Android && Android.load() !== JSON.stringify(store)) note("Spielstand wird nicht gespeichert");

    goHome();
    const size = innerWidth + "x" + innerHeight + " @" + devicePixelRatio;
    Android.report((problems.length ? "FAIL " : "OK ") + JSON.stringify({ rounds, size, voice, spoken, problems }));
  } catch (e) {
    try { store = mergeStore(JSON.parse(saved)); window.__noSave = false; } catch (ignore) {}
    (window.Android ? Android.report.bind(Android) : console.log)("FAIL " + JSON.stringify({ error: String(e && e.stack || e), problems }));
  }
})();
