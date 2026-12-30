// Der Rahmen von MeinPlayer um die Seite. index.html bleibt, wie sie ist: Hier steht nur, was in der App anders sein muss.
// Die Funktionen der Seite stehen frei da und lassen sich darum von hier aus umhüllen.
(() => {
  "use strict";
  const app = window.Android;
  if (!app) return;
  // Eine sehr alte Anzeige versteht das Blatt nicht: Bilder und Buchstaben wären winzig und lägen aneinander. Dann sagt es lieber die App.
  if (!(window.CSS && CSS.supports("aspect-ratio", "1"))) { app.at("alt", ""); return; }
  // Die laufende Runde geht mit: Beendet das Gerät die Seite im Hintergrund, macht das Kind dort weiter.
  const tell = () => app.at(current === "game" && task && !task.solved ? "aufgabe" : current, round && (current === "game" || current === "intro") ? JSON.stringify(round) : "");
  const evening = () => app.at("abend", round && current === "game" ? JSON.stringify(round) : "");

  // Die App weiss immer, wo das Kind gerade ist: Der Abend wartet, bis eine Aufgabe fertig ist.
  const show0 = show;
  show = name => { show0(name); tell(); };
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

  // Der Elternbereich öffnet sich erst, wenn die App nach der PIN gefragt hat.
  const parents0 = openParents;
  openParents = () => {
    if (current !== "parents") { app.parents(); return; }
    parents0();
  };
  window.__parents = () => { parents0(); $("voice-note").hidden = app.voiceState() !== "missing"; };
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
