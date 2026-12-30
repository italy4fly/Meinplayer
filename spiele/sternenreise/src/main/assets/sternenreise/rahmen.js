// Der Rahmen von MeinPlayer um die Seite. index.html bleibt, wie sie ist: Hier steht nur, was in der App anders sein muss.
// Die Funktionen der Seite stehen frei da und lassen sich darum von hier aus umhüllen.
(() => {
  "use strict";
  const app = window.Android;
  if (!app) return;
  const tell = () => app.at(current === "game" && task && !task.solved ? "aufgabe" : current);

  // Die App weiss immer, wo das Kind gerade ist: Der Abend wartet, bis eine Aufgabe fertig ist.
  const show0 = show;
  show = name => { show0(name); tell(); };
  const solved0 = solved;
  solved = () => { const rest = solved0(); tell(); return rest; };

  // Ist es für heute genug, fängt keine neue Aufgabe und keine neue Runde mehr an. Eine fertige Runde bekommt ihren Sticker noch.
  const next0 = nextTask;
  nextTask = lead => { if (round.done < round.len && !app.more()) { app.at("abend"); return; } next0(lead); tell(); };
  const start0 = startGame;
  startGame = id => { if (app.more()) start0(id); else app.at("abend"); };

  // Der Elternbereich öffnet sich erst, wenn die App nach der PIN gefragt hat.
  const parents0 = openParents;
  openParents = () => {
    if (current !== "parents") { app.parents(); return; }
    parents0();
  };
  window.__parents = () => { parents0(); $("voice-note").hidden = app.voiceState() !== "missing"; };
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
