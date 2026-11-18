/* Code partagé par index.html et express.html (et l'appli Android) : libellés, formats, échiquier SVG, revue d'une partie. */

const LABELS = { BOOK: 'Théorique', BRILLIANT: 'Brillant !!', BEST: 'Meilleur', GOOD: 'Bon', INACCURACY: 'Imprécision', MISTAKE: 'Erreur', BLUNDER: 'Gaffe' };
const PHASES = { OPENING: 'Ouverture', MIDDLEGAME: 'Milieu', ENDGAME: 'Finale' };
const $ = id => document.getElementById(id);
function badge(c) { return `<span class="badge ${c}">${LABELS[c]}</span>`; }
function fmt(cp) { return (cp > 0 ? '+' : '') + (cp / 100).toFixed(2); }
function esc(s) { return s.replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c])); }
const COLORS = { WHITE: 'Blancs', BLACK: 'Noirs' };
const OUTCOMES = { WIN: 'Gain', DRAW: 'Nulle', LOSS: 'Défaite' };
const TIME_CLASSES = { BULLET: 'Bullet', BLITZ: 'Blitz', RAPID: 'Rapide', DAILY: 'Daily', UNKNOWN: '?' };

const SYMBOLS = {
  BRILLIANT: { text: '!!', color: 'var(--brilliant)', tint: 'lastBrilliant' },
  INACCURACY: { text: '?!', color: 'var(--inaccuracy)', tint: 'lastInacc' },
  MISTAKE: { text: '?', color: 'var(--mistake)', tint: 'lastMistake' },
  BLUNDER: { text: '??', color: 'var(--blunder)', tint: 'lastBlunder' }
};

function winPercent(cp) { return 50 + 50 * (2 / (1 + Math.exp(-0.00368208 * cp)) - 1); }

/** Précision d'un coup (formule de Lichess) à partir des chances de gain avant et après, vues par le joueur. */
function moveAccuracy(m) {
  const drop = Math.max(0, winPercent(m.cpBefore) - winPercent(m.cpAfter));
  return Math.min(100, Math.max(0, 103.1668 * Math.exp(-0.04354 * drop) - 3.1669));
}

/**
 * Revue complète d'une partie analysée : échiquier, barre d'évaluation, liste des coups, navigation,
 * meilleur coup, courbe cliquable, précision. Renvoie { step(delta) } pour la navigation au clavier.
 */
function gameReview(container, data, options = {}) {
  const moves = data.moves;
  const n = moves.length;
  const h = data.headers || {};
  let k = 0;                                   // 0 = position de départ, k = après le k-ième demi-coup
  let flipped = options.color === 'BLACK';
  let showBest = false;

  const position = i => i === 0 ? moves[0].fen : (i < n ? moves[i].fen : data.finalFen);
  const whiteCp = i => {
    if (i === 0) return moves[0].cpBefore;
    const m = moves[i - 1];
    return m.color === 'WHITE' ? m.cpAfter : -m.cpAfter;
  };

  // Précision et bilan par camp
  const side = color => {
    const mine = moves.filter(m => m.color === color);
    const judged = mine.filter(m => !m.book);
    const accuracy = judged.length ? judged.reduce((a, m) => a + moveAccuracy(m), 0) / judged.length : null;
    const count = c => mine.filter(m => m.classification === c).length;
    return { accuracy, count };
  };
  const white = side('WHITE'), black = side('BLACK');

  container.innerHTML = `
    <div class="review">
      <div class="review-left">
        <div class="player-bar" data-pos="top"></div>
        <div class="review-board-row">
          <div class="evalbar"><div class="evalbar-fill"></div><span class="evalbar-text"></span></div>
          <div class="review-board"></div>
        </div>
        <div class="player-bar" data-pos="bottom"></div>
        <div class="viewer-nav review-nav">
          <button data-act="first" title="Début (Origine)">⏮</button>
          <button data-act="prev" title="Coup précédent (←)">◀</button>
          <button data-act="next" title="Coup suivant (→)">▶</button>
          <button data-act="last" title="Fin">⏭</button>
          <button data-act="flip" title="Retourner l'échiquier">⟲</button>
          <label class="status"><input type="checkbox" data-act="best"> montrer le meilleur coup</label>
        </div>
      </div>
      <div class="review-right">
        <div class="review-summary">
          ${options.opening ? `<div class="status">${esc(options.opening)}</div>` : ''}
          <table class="mini"><thead><tr><th></th><th class="num">Blancs</th><th class="num">Noirs</th></tr></thead><tbody>
            <tr><td><strong>Précision</strong></td><td class="num"><strong>${white.accuracy == null ? '—' : Math.round(white.accuracy) + ' %'}</strong></td>
              <td class="num"><strong>${black.accuracy == null ? '—' : Math.round(black.accuracy) + ' %'}</strong></td></tr>
            ${['BRILLIANT', 'BEST', 'GOOD', 'BOOK', 'INACCURACY', 'MISTAKE', 'BLUNDER'].map(c => `<tr><td><span class="badge ${c}">${LABELS[c]}</span></td>
              <td class="num">${white.count(c)}</td><td class="num">${black.count(c)}</td></tr>`).join('')}
          </tbody></table>
        </div>
        <div class="review-info"></div>
        <div class="review-moves"></div>
      </div>
    </div>
    <div class="review-graph"></div>
    <div class="row" style="margin:6px 0 0">
      ${options.link ? `<a class="button-link" href="${esc(options.link)}" target="_blank" rel="noopener">Voir la partie sur Chess.com</a>` : ''}
    </div>`;

  const q = sel => container.querySelector(sel);

  // Liste des coups : une ligne par coup complet
  const rows = [];
  for (let i = 0; i < n; i += 2) {
    const cell = j => {
      if (j >= n) return '<span></span>';
      const m = moves[j];
      const s = SYMBOLS[m.classification];
      return `<span class="mv ${m.book ? 'book' : ''}" data-k="${j + 1}">${esc(m.san)}${s ? `<sup style="color:${s.color}">${s.text}</sup>` : ''}</span>`;
    };
    rows.push(`<div class="mv-row"><span class="mv-num">${i / 2 + 1}.</span>${cell(i)}${cell(i + 1)}</div>`);
  }
  q('.review-moves').innerHTML = rows.join('');
  q('.review-moves').addEventListener('click', e => {
    const el = e.target.closest('[data-k]');
    if (el) go(Number(el.dataset.k));
  });

  q('[data-act="first"]').addEventListener('click', () => go(0));
  q('[data-act="prev"]').addEventListener('click', () => go(k - 1));
  q('[data-act="next"]').addEventListener('click', () => go(k + 1));
  q('[data-act="last"]').addEventListener('click', () => go(n));
  q('[data-act="flip"]').addEventListener('click', () => { flipped = !flipped; draw(); });
  q('[data-act="best"]').addEventListener('change', e => { showBest = e.target.checked; draw(); });

  function go(i) {
    k = Math.max(0, Math.min(n, i));
    draw();
  }

  function playerBar(color) {
    const name = color === 'WHITE' ? h.white : h.black;
    const elo = color === 'WHITE' ? h.whiteElo : h.blackElo;
    const you = options.color === color ? ' <span class="status">(toi)</span>' : '';
    const turn = (k % 2 === 0) === (color === 'WHITE') && k < n ? ' <span class="turn-dot" title="Trait"></span>' : '';
    return `<span>${color === 'WHITE' ? '♔' : '♚'} <strong>${esc(name || COLORS[color])}</strong>${elo ? ` (${esc(elo)})` : ''}${you}${turn}</span>`;
  }

  function draw() {
    const last = k > 0 ? moves[k - 1] : null;
    const sym = last ? SYMBOLS[last.classification] : null;
    const canShowBest = last && last.bestUci && last.bestUci !== last.uci && !last.book;
    let fen, arrows = [], badges = [];
    if (showBest && canShowBest) {
      fen = last.fen;                                          // position avant le coup
      arrows = [{ uci: last.uci, kind: 'played' }, { uci: last.bestUci, kind: 'best' }];
    } else {
      fen = position(k);
      if (last) {
        arrows = [{ uci: last.uci, kind: sym ? sym.tint : 'lastNeutral' }];
        if (sym) badges = [{ square: last.uci.slice(2, 4), text: sym.text, color: sym.color }];
      }
    }
    q('.review-board').innerHTML = boardSvg(fen, flipped, arrows, badges);
    q('[data-pos="top"]').innerHTML = playerBar(flipped ? 'WHITE' : 'BLACK');
    q('[data-pos="bottom"]').innerHTML = playerBar(flipped ? 'BLACK' : 'WHITE');

    // Barre d'évaluation (chances de gain des Blancs)
    const cp = whiteCp(k);
    const pctWhite = winPercent(cp);
    const fill = q('.evalbar-fill');
    fill.style.height = pctWhite + '%';
    fill.style.top = flipped ? '0' : 'auto';
    fill.style.bottom = flipped ? 'auto' : '0';
    q('.evalbar-text').textContent = Math.abs(cp) >= 1000 ? 'mat' : (cp > 0 ? '+' : '') + (cp / 100).toFixed(1);
    q('.evalbar-text').className = 'evalbar-text ' + ((cp >= 0) !== flipped ? 'bottom' : 'top');

    // Infos sur le coup
    let info;
    if (!last) {
      info = `<p style="margin:0">Position de départ. Utilise ▶ ou → pour avancer.</p>`;
    } else {
      const best = last.book ? 'Coup théorique.'
        : last.bestUci === last.uci ? '<strong>C\'était le meilleur coup.</strong>'
        : last.bestSan ? `Meilleur coup : <strong style="color:var(--best)">${esc(last.bestSan)}</strong>${canShowBest && !showBest ? ' (coche « montrer le meilleur coup »)' : ''}` : '';
      info = `<p style="margin:0 0 4px"><span class="san-cell">${Math.ceil(last.ply / 2)}${last.color === 'WHITE' ? '.' : '…'} ${esc(last.san)}</span>
        <span class="badge ${last.classification}">${LABELS[last.classification]}</span>
        ${last.book ? '' : `<span class="status">${last.cpLoss > 0 ? '−' + (last.cpLoss / 100).toFixed(2).replace('.', ',') : '0'} · ${fmt(last.cpBefore)} → ${fmt(last.cpAfter)}</span>`}</p>
        <p style="margin:0">${best}</p>`;
    }
    q('.review-info').innerHTML = info + `<p class="status" style="margin:6px 0 0">Coup ${k} / ${n}</p>`;

    // Coup courant dans la liste
    container.querySelectorAll('.mv.current').forEach(el => el.classList.remove('current'));
    const current = container.querySelector(`.mv[data-k="${k}"]`);
    if (current) {
      current.classList.add('current');
      const list = q('.review-moves');
      const top = current.offsetTop - list.offsetTop;
      if (top < list.scrollTop || top > list.scrollTop + list.clientHeight - 30) list.scrollTop = top - list.clientHeight / 2;
    }
    q('.review-graph').innerHTML = reviewGraph(moves, k);
    q('.review-graph svg').addEventListener('click', e => {
      const box = e.currentTarget.getBoundingClientRect();
      go(Math.round((e.clientX - box.left) / box.width * n));
    });
  }

  draw();
  return { step: d => go(Number.isFinite(d) ? k + d : (d < 0 ? 0 : n)) };
}

/** Courbe des chances de gain des Blancs, cliquable, avec le coup courant. */
function reviewGraph(moves, current) {
  const n = moves.length, W = 680, H = 110;
  const cps = [moves[0].cpBefore, ...moves.map(m => m.color === 'WHITE' ? m.cpAfter : -m.cpAfter)];
  const x = i => i * W / Math.max(1, n);
  const y = cp => H - winPercent(cp) / 100 * H;
  const line = cps.map((cp, i) => `${x(i).toFixed(1)},${y(cp).toFixed(1)}`).join(' ');
  const dots = moves.map((m, i) => SYMBOLS[m.classification]
    ? `<circle cx="${x(i + 1)}" cy="${y(cps[i + 1])}" r="3.5" fill="${SYMBOLS[m.classification].color}"/>` : '').join('');
  return `<svg viewBox="0 0 ${W} ${H}" class="review-curve" role="img" aria-label="Courbe d'évaluation (cliquer pour aller au coup)">
    <rect width="${W}" height="${H}" fill="var(--black-area)"/>
    <polygon points="0,${H} ${line} ${W},${H}" fill="var(--white-area)"/>
    <line x1="0" x2="${W}" y1="${H / 2}" y2="${H / 2}" stroke="var(--grid)" stroke-dasharray="4 4"/>
    <line x1="${x(current)}" x2="${x(current)}" y1="0" y2="${H}" stroke="var(--accent)" stroke-width="2"/>
    ${dots}</svg>`;
}

// ------------------------------------------------------------------ Échiquier
const GLYPHS = { k: '♚', q: '♛', r: '♜', b: '♝', n: '♞', p: '♟' };
const SQ = 40;
/** Styles des flèches : coup joué (rouge), théorie (vert), coup brillant (bleu), prise possible (gris, pointillés). */
const ARROWS = {
  played:    { color: 'rgba(208,57,43,.9)',  width: 7, tint: 'rgba(208,57,43,.28)', z: 3 },
  theory:    { color: 'rgba(47,143,91,.75)', width: 5, z: 1 },
  brilliant: { color: 'rgba(31,155,180,.95)', width: 7, tint: 'rgba(31,155,180,.3)', z: 3 },
  capture:   { color: 'rgba(90,90,95,.8)',   width: 5, dash: '7 6', z: 2 },
  opponent:  { color: 'rgba(90,90,95,.85)',  width: 6, tint: 'rgba(90,90,95,.2)', z: 2 },
  best:      { color: 'rgba(47,143,91,.85)', width: 7, z: 4 },
  // Surlignage seul (sans flèche) du dernier coup, coloré selon sa qualité
  lastNeutral:   { tint: 'rgba(205,210,106,.55)', noLine: true },
  lastInacc:     { tint: 'rgba(212,160,23,.45)', noLine: true },
  lastMistake:   { tint: 'rgba(224,123,36,.5)', noLine: true },
  lastBlunder:   { tint: 'rgba(208,57,43,.45)', noLine: true },
  lastBrilliant: { tint: 'rgba(31,155,180,.45)', noLine: true }
};

/** "e4" -> {col, row} à l'écran (row 0 = en haut), selon le sens de l'échiquier. */
function squareXY(square, flipped) {
  const file = square.charCodeAt(0) - 97;
  const rank = Number(square[1]);
  const col = flipped ? 7 - file : file;
  const row = flipped ? rank - 1 : 8 - rank;
  return { x: col * SQ, y: row * SQ };
}

/**
 * Dessine une position FEN en SVG. arrows = [{uci, kind: 'played' | 'theory'}].
 * flipped = true pour voir l'échiquier du côté des Noirs.
 */
function boardSvg(fen, flipped, arrows, badges = []) {
  const rows = fen.split(' ')[0].split('/');
  let squares = '', pieces = '', coords = '';
  for (let r = 0; r < 8; r++) {
    for (let c = 0; c < 8; c++) {
      const dark = (r + c) % 2 === 1;
      squares += `<rect x="${c * SQ}" y="${r * SQ}" width="${SQ}" height="${SQ}" fill="${dark ? '#b58863' : '#f0d9b5'}"/>`;
    }
  }
  rows.forEach((rowText, rankIdx) => {
    let file = 0;
    for (const ch of rowText) {
      if (/\d/.test(ch)) { file += Number(ch); continue; }
      const square = String.fromCharCode(97 + file) + (8 - rankIdx);
      const { x, y } = squareXY(square, flipped);
      const white = ch === ch.toUpperCase();
      pieces += `<text x="${x + SQ / 2}" y="${y + SQ / 2 + 1}" text-anchor="middle" dominant-baseline="central"
        font-size="32" class="${white ? 'pw' : 'pb'}">${GLYPHS[ch.toLowerCase()]}&#xFE0E;</text>`;
      file++;
    }
  });
  for (let i = 0; i < 8; i++) {
    const fileLetter = String.fromCharCode(97 + (flipped ? 7 - i : i));
    const rankNumber = flipped ? i + 1 : 8 - i;
    coords += `<text x="${i * SQ + SQ - 3}" y="${8 * SQ - 3}" text-anchor="end" font-size="9" class="coord">${fileLetter}</text>`;
    coords += `<text x="3" y="${i * SQ + 10}" font-size="9" class="coord">${rankNumber}</text>`;
  }
  const highlight = arrows.filter(a => ARROWS[a.kind].tint).flatMap(a =>
    [a.uci.slice(0, 2), a.uci.slice(2, 4)].map(sq => {
      const { x, y } = squareXY(sq, flipped);
      return `<rect x="${x}" y="${y}" width="${SQ}" height="${SQ}" fill="${ARROWS[a.kind].tint}"/>`;
    })).join('');
  const lines = arrows.filter(a => !ARROWS[a.kind].noLine).sort((a, b) => ARROWS[a.kind].z - ARROWS[b.kind].z).map(a => {
    const style = ARROWS[a.kind];
    const from = squareXY(a.uci.slice(0, 2), flipped), to = squareXY(a.uci.slice(2, 4), flipped);
    const x1 = from.x + SQ / 2, y1 = from.y + SQ / 2, x2 = to.x + SQ / 2, y2 = to.y + SQ / 2;
    const len = Math.hypot(x2 - x1, y2 - y1), shorten = 12;
    const ex = x2 - (x2 - x1) * shorten / len, ey = y2 - (y2 - y1) * shorten / len;
    return `<line x1="${x1}" y1="${y1}" x2="${ex}" y2="${ey}" stroke="${style.color}" stroke-width="${style.width}"
      stroke-linecap="round" ${style.dash ? `stroke-dasharray="${style.dash}"` : ''} marker-end="url(#ah-${a.kind})"/>`;
  }).join('');
  const markers = Object.entries(ARROWS).filter(([, s]) => !s.noLine).map(([kind, s]) =>
    `<marker id="ah-${kind}" viewBox="0 0 10 10" refX="3" refY="5" markerWidth="${s.width >= 7 ? 3 : 3.4}"
      markerHeight="${s.width >= 7 ? 3 : 3.4}" orient="auto"><path d="M0 0L10 5L0 10Z" fill="${s.color}"/></marker>`).join('');
  // Pastille (symbole du coup) dans le coin haut-droit de la case
  const marks = badges.map(b => {
    const { x, y } = squareXY(b.square, flipped);
    return `<circle cx="${x + SQ - 7}" cy="${y + 7}" r="8" fill="${b.color}" stroke="#fff" stroke-width="1.2"/>
      <text x="${x + SQ - 7}" y="${y + 7.5}" text-anchor="middle" dominant-baseline="central" font-size="8.5"
        font-weight="700" fill="#fff" font-family="system-ui, sans-serif">${esc(b.text)}</text>`;
  }).join('');
  return `<svg viewBox="0 0 ${8 * SQ} ${8 * SQ}" class="board" role="img" aria-label="Échiquier">
    <defs>${markers}</defs>
    ${squares}${highlight}${coords}${pieces}${lines}${marks}</svg>`;
}
