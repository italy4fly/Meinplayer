// Zeichnet das Bild für „Spielen“ und die schlafende Rakete: node zeichne.js <Ordner>. Danach als WebP nach src/main/res/drawable-nodpi.
const { chromium } = require("playwright"); const fs = require("fs"), path = require("path");
let seed = 7; const rnd = () => (seed = (seed * 16807) % 2147483647) / 2147483647;
const ball = (id, light, mid, dark) => `<radialGradient id="${id}" cx=".34" cy=".28" r=".85"><stop offset="0" stop-color="${light}"/><stop offset=".5" stop-color="${mid}"/><stop offset="1" stop-color="${dark}"/></radialGradient>`;
const down = (id, ...c) => `<linearGradient id="${id}" x1="0" y1="0" x2="0" y2="1">${c.map((x, i) => `<stop offset="${i / (c.length - 1)}" stop-color="${x}"/>`).join("")}</linearGradient>`;
const across = (id, ...c) => down(id, ...c).replace('x2="0" y2="1"', 'x2="1" y2="0"');
const star = (x, y, r, fill = "url(#gold)", extra = "") => { let d = ""; for (let i = 0; i < 10; i++) { const a = -Math.PI / 2 + i * Math.PI / 5, q = i % 2 ? r * .52 : r; d += `${i ? "L" : "M"}${(x + q * Math.cos(a)).toFixed(1)} ${(y + q * Math.sin(a)).toFixed(1)}`; } return `<path d="${d}Z" fill="${fill}" stroke="${fill}" stroke-width="${r * .3}" stroke-linejoin="round" ${extra}/>`; };
// Offen und neugierig, oder zu und zufrieden.
const eyes = (x, y, w, s, sleepy) => [-1, 1].map(k => sleepy ? `<path d="M${x + k * w - s} ${y} q${s} ${s * .95} ${s * 2} 0" fill="none" stroke="#27305C" stroke-width="${s * .42}" stroke-linecap="round"/>` : `<ellipse cx="${x + k * w}" cy="${y}" rx="${s * .72}" ry="${s * .9}" fill="#27305C"/><circle cx="${x + k * w + s * .22}" cy="${y - s * .34}" r="${s * .27}" fill="#fff"/>`).join("") + [-1, 1].map(k => `<ellipse cx="${x + k * w * 1.55}" cy="${y + s * 1.15}" rx="${s * .7}" ry="${s * .42}" fill="#FF8C84" opacity=".55"/>`).join("");
const smile = (x, y, w) => `<path d="M${x - w} ${y} q${w} ${w * .95} ${w * 2} 0" fill="none" stroke="#27305C" stroke-width="${w * .3}" stroke-linecap="round"/>`;
const planet = (x, y, r, fill, more = "") => `<g><circle cx="${x}" cy="${y}" r="${r * 1.5}" fill="url(#halo)" opacity=".5"/><circle cx="${x}" cy="${y}" r="${r}" fill="url(#${fill})"/>${more}<circle cx="${x}" cy="${y}" r="${r}" fill="url(#shade)"/></g>`;
const word = (t, x, y, s, fill = "#fff") => `<text x="${x}" y="${y}" font-family="Baloo" font-weight="700" font-size="${s}" text-anchor="middle" fill="${fill}">${t}</text>`;

const rocket = (sleepy) => `
  ${sleepy ? "" : `<path d="M-30 128 Q0 268 30 128Z" fill="url(#fire)"/><path d="M-16 128 Q0 210 16 128Z" fill="#FFF3C9"/>`}
  <path d="M-52 40 Q-112 74 -100 138 Q-74 112 -40 112Z" fill="url(#finL)"/><path d="M52 40 Q112 74 100 138 Q74 112 40 112Z" fill="url(#finR)"/>
  <rect x="-32" y="112" width="64" height="20" rx="8" fill="#5A67A6"/>
  <path d="M0 -176 C64 -124 78 -40 62 60 Q56 100 44 118 L-44 118 Q-56 100 -62 60 C-78 -40 -64 -124 0 -176Z" fill="url(#hull)"/>
  <path d="M0 -176 C33 -149 53 -114 63 -74 Q0 -52 -63 -74 C-53 -114 -33 -149 0 -176Z" fill="url(#nose)"/>
  <path d="M-64 46 Q0 68 64 46 L60 70 Q0 92 -60 70Z" fill="url(#gold)"/>
  <circle cx="0" cy="-10" r="49" fill="url(#gold)"/><circle cx="0" cy="-10" r="39" fill="${sleepy ? "#33406F" : "#BFE9FA"}"/>
  <clipPath id="glass"><circle cx="0" cy="-10" r="39"/></clipPath>
  <g clip-path="url(#glass)"><g transform="translate(0,${sleepy ? 2 : 0})">
    <path d="M-30 -48 L-34 -14 L-6 -28Z M30 -48 L34 -14 L6 -28Z" fill="#E8793A"/><path d="M-26 -40 L-28 -20 L-13 -28Z M26 -40 L28 -20 L13 -28Z" fill="#5B3A3A"/>
    <ellipse cx="0" cy="-4" rx="32" ry="27" fill="url(#fox)"/><path d="M-32 -2 Q-22 26 0 26 Q22 26 32 -2 Q16 -6 0 8 Q-16 -6 -32 -2Z" fill="#FFF4E2"/><ellipse cx="0" cy="8" rx="4.6" ry="3.6" fill="#27305C"/>
    ${eyes(0, -5, 14, 5.6, sleepy)}<path d="M-6 14 q3 4 6 0 q3 4 6 0" fill="none" stroke="#27305C" stroke-width="2" stroke-linecap="round"/>
    <ellipse cx="0" cy="40" rx="30" ry="16" fill="#5C7DE0"/></g></g>
  <path d="M-27 -26 Q-18 -42 -2 -43" fill="none" stroke="#fff" stroke-width="6" stroke-linecap="round" opacity=".75"/>
  <path d="M-44 -96 Q-58 -40 -52 20" fill="none" stroke="#fff" stroke-width="8" stroke-linecap="round" opacity=".55"/>`;

const scene = night => {
  seed = 7; let dots = ""; for (let i = 0; i < 130; i++) dots += `<circle cx="${(rnd() * 1280).toFixed(0)}" cy="${(rnd() * 560).toFixed(0)}" r="${(.8 + rnd() * 2).toFixed(1)}" fill="#fff" opacity="${(.25 + rnd() * .6).toFixed(2)}"/>`;
  const hill = (y, amp, fill, shift) => { let d = `M0 720 L0 ${y}`; for (let x = 0; x <= 1280; x += 40) d += ` L${x} ${(y - amp * Math.sin(x / 210 + shift) - amp * .5 * Math.sin(x / 97 + shift * 2)).toFixed(1)}`; return `<path d="${d} L1280 720Z" fill="${fill}"/>`; };
  const crater = (x, y, w) => `<ellipse cx="${x}" cy="${y}" rx="${w}" ry="${w * .27}" fill="#5D5AA5" opacity=".5"/><ellipse cx="${x}" cy="${y + w * .06}" rx="${w * .86}" ry="${w * .2}" fill="#8D8AD0" opacity=".6"/>`;
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1280 720" width="1280" height="720"><defs>
    ${down("sky", ...(night ? ["#0C1030", "#191F50", "#2C2F6E"] : ["#2B2C86", "#5A4DB8", "#A86FCB", "#F2A3B8"]))}
    ${ball("coral", "#FFC7A3", "#FF8E74", "#D9576B")}${ball("mint", "#C9F7E3", "#58CDB9", "#24899A")}${ball("sun", "#FFF0B5", "#FFC85A", "#E8893F")}${ball("blue", "#CFEBFF", "#6FA8F2", "#4361C4")}${ball("fox", "#FFB070", "#F08A45", "#D9652F")}
    <radialGradient id="halo"><stop offset=".55" stop-color="#fff" stop-opacity=".5"/><stop offset="1" stop-color="#fff" stop-opacity="0"/></radialGradient>
    <radialGradient id="glow"><stop offset="0" stop-color="#FFE3A0" stop-opacity=".5"/><stop offset="1" stop-color="#FFE3A0" stop-opacity="0"/></radialGradient>
    <radialGradient id="shade" cx=".3" cy=".25" r=".95"><stop offset=".6" stop-color="#1B1650" stop-opacity="0"/><stop offset="1" stop-color="#1B1650" stop-opacity=".42"/></radialGradient>
    ${across("hull", "#FFFFFF", "#F3F0FA", "#BFC2E4")}${across("nose", "#FF8E7E", "#F0605F", "#B93E5E")}${across("finL", "#FF8E7E", "#D84D60")}${across("finR", "#E9585F", "#A83558")}${down("gold", "#FFE08A", "#F5B84B")}${down("fire", "#FFD66B", "#FF8A4C", "rgba(255,120,90,0)")}
    ${down("near", "#A7A3E2", "#6D69B8")}${down("far", "#7D74C6", "#5F57A8")}${down("moonface", "#FFF3C4", "#F6CF72")}
    </defs>
    <rect width="1280" height="720" fill="url(#sky)"/>${dots}
    ${night ? "" : '<ellipse cx="260" cy="420" rx="420" ry="120" fill="#fff" opacity=".06"/><ellipse cx="1010" cy="330" rx="420" ry="110" fill="#fff" opacity=".07"/>'}
    <g ${night ? 'opacity=".62"' : ""}>
      ${planet(205, 190, 88, "coral", word("A", 205, 233, 124))}
      <g transform="rotate(-16 1060 190)"><path d="M922 190 a138 34 0 0 1 276 0" fill="none" stroke="#FFE3A1" stroke-width="13" opacity=".8"/>${planet(1060, 190, 82, "mint", "")}<path d="M922 190 a138 34 0 0 0 276 0" fill="none" stroke="#FFE3A1" stroke-width="13"/></g>${word("3", 1056, 214, 112)}
      ${planet(1000, 470, 54, "sun", eyes(1000, 463, 17, 8, night) + smile(1000, 482, 8))}
      ${planet(330, 440, 46, "blue", eyes(330, 434, 14, 7, night) + smile(330, 450, 7))}
      ${star(440, 110, 22)}${star(838, 92, 17)}${star(470, 330, 15)}${star(850, 330, 21)}${star(90, 380, 17)}${star(1190, 380, 16)}
    </g>
    ${hill(604, 16, "url(#far)", .7)}${hill(650, 14, "url(#near)", 2.4)}${crater(180, 682, 78)}${crater(420, 664, 36)}${crater(930, 690, 70)}${crater(1140, 668, 44)}
    ${night ? `<rect width="1280" height="720" fill="#0E1238" opacity=".42"/>
      <g transform="translate(640,128) rotate(-14)"><circle r="190" fill="url(#glow)" opacity=".5"/><path d="M22 -74 A76 76 0 1 0 66 44 A62 62 0 1 1 22 -74Z" fill="url(#moonface)"/><path d="M-52 4 q9 9 18 0" fill="none" stroke="#7A5A33" stroke-width="4.5" stroke-linecap="round"/><path d="M-36 30 q8 8 17 3" fill="none" stroke="#7A5A33" stroke-width="4" stroke-linecap="round"/><circle cx="-52" cy="20" r="6" fill="#FF9E7A" opacity=".5"/></g>
      <ellipse cx="640" cy="640" rx="150" ry="20" fill="#0C0F30" opacity=".5"/><circle cx="640" cy="482" r="250" fill="url(#glow)" opacity=".45"/>
      <g transform="translate(640,494) scale(1.12)">${rocket(true)}</g>
      <g fill="#DDE3FF" font-family="Baloo" font-weight="700"><text x="742" y="380" font-size="34" opacity=".9">z</text><text x="768" y="340" font-size="46" opacity=".8">z</text><text x="802" y="292" font-size="60" opacity=".65">z</text></g>`
    : `<path d="M150 590 Q360 640 556 484" fill="none" stroke="#FFE7A8" stroke-width="9" stroke-linecap="round" stroke-dasharray="1 30" opacity=".95"/>
      <g transform="translate(652,352) rotate(24) scale(1.24)">${rocket(false)}</g>`}
  </svg>`;
};
(async () => {
  const out = process.argv[2]; const font = fs.readFileSync(path.join(__dirname, "../src/main/assets/sternenreise/fonts/Baloo2-Bold.woff2")).toString("base64");
  const b = await chromium.launch(); const p = await b.newPage({ viewport: { width: 1280, height: 720 } });
  for (const night of [false, true]) { await p.setContent(`<style>@font-face{font-family:Baloo;src:url(data:font/woff2;base64,${font})}body{margin:0}</style>${scene(night)}`); await p.evaluate(() => document.fonts.ready); await p.waitForTimeout(100); await p.screenshot({ path: path.join(out, night ? "reise_schlaf.png" : "reise_karte.png") }); }
  await b.close();
})();
