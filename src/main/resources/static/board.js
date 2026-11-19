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
  const highlight = highlightSvg(arrows, flipped);
  // Pastille (symbole du coup) dans le coin haut-droit de la case
  const marks = badges.map(b => {
    const { x, y } = squareXY(b.square, flipped);
    return `<circle cx="${x + SQ - 7}" cy="${y + 7}" r="8" fill="${b.color}" stroke="#fff" stroke-width="1.2"/>
      <text x="${x + SQ - 7}" y="${y + 7.5}" text-anchor="middle" dominant-baseline="central" font-size="8.5"
        font-weight="700" fill="#fff" font-family="system-ui, sans-serif">${esc(b.text)}</text>`;
  }).join('');
  return `<svg viewBox="0 0 ${8 * SQ} ${8 * SQ}" class="board" role="img" aria-label="Échiquier">
    ${squares}${highlight}${coords}${pieces}${arrowsSvg(arrows, flipped)}${marks}</svg>`;
}

/** Cases colorées (départ et arrivée) des flèches qui ont une teinte. */
function highlightSvg(arrows, flipped) {
  return arrows.filter(a => ARROWS[a.kind].tint).flatMap(a =>
    [a.uci.slice(0, 2), a.uci.slice(2, 4)].map(sq => {
      const { x, y } = squareXY(sq, flipped);
      return `<rect x="${x}" y="${y}" width="${SQ}" height="${SQ}" fill="${ARROWS[a.kind].tint}"/>`;
    })).join('');
}

/** Flèches (avec leurs pointes), dans le repère 320 × 320 de l'échiquier. */
function arrowsSvg(arrows, flipped) {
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
  return lines ? `<defs>${markers}</defs>${lines}` : '';
}

// ------------------------------------------------------------------ Échiquier animé (revue d'une partie)

/** Pastille de qualité posée sur la case d'arrivée, comme sur Chess.com (tous les coups, théorie comprise). */
const MOVE_BADGES = {
  BOOK: { color: 'var(--book)', tint: 'rgba(168,136,96,.45)',
    icon: '<svg viewBox="0 0 20 20"><path d="M4 4.5c2-.9 4-.9 6 .4 2-1.3 4-1.3 6-.4v11c-2-.9-4-.9-6 .4-2-1.3-4-1.3-6-.4z" fill="none" stroke="#fff" stroke-width="1.8" stroke-linejoin="round"/><path d="M10 4.9v11" stroke="#fff" stroke-width="1.6"/></svg>' },
  BRILLIANT: { color: 'var(--brilliant)', tint: 'rgba(31,155,180,.45)', text: '!!' },
  BEST: { color: 'var(--best)', tint: 'rgba(47,143,91,.42)', text: '★' },
  GOOD: { color: 'var(--good)', tint: 'rgba(106,168,79,.4)', text: '✓' },
  INACCURACY: { color: 'var(--inaccuracy)', tint: 'rgba(212,160,23,.45)', text: '?!' },
  MISTAKE: { color: 'var(--mistake)', tint: 'rgba(224,123,36,.5)', text: '?' },
  BLUNDER: { color: 'var(--blunder)', tint: 'rgba(208,57,43,.48)', text: '??' }
};

/** "rnbqkbnr/…" -> { "e1": "K", … } */
function fenPieces(fen) {
  const map = {};
  fen.split(' ')[0].split('/').forEach((rowText, rankIdx) => {
    let file = 0;
    for (const ch of rowText) {
      if (/\d/.test(ch)) { file += Number(ch); continue; }
      map[String.fromCharCode(97 + file) + (8 - rankIdx)] = ch;
      file++;
    }
  });
  return map;
}

/**
 * Échiquier dont les pièces glissent d'une case à l'autre. Chaque pièce est un élément gardé d'une
 * position à la suivante : le coup joué (move = {from, to}) dit quelle pièce bouge, les autres
 * changements (roque, prise en passant, promotion, saut de plusieurs coups) sont appariés par type
 * de pièce, au plus près. Les pièces prises s'estompent, celles qui réapparaissent (retour arrière) aussi.
 */
function animatedBoard(root) {
  root.classList.add('aboard');
  root.innerHTML = `<svg class="aboard-squares" viewBox="0 0 320 320" aria-hidden="true"></svg>
    <svg class="aboard-tint" viewBox="0 0 320 320" aria-hidden="true"></svg>
    <div class="aboard-pieces"></div>
    <svg class="aboard-arrows" viewBox="0 0 320 320" aria-hidden="true"></svg>
    <div class="aboard-badge" hidden></div>`;
  const layer = root.querySelector('.aboard-pieces');
  const badgeEl = root.querySelector('.aboard-badge');
  let flipped = null;
  let placed = {};                                   // case -> { el, piece }

  function drawSquares() {
    let s = '';
    for (let r = 0; r < 8; r++) for (let c = 0; c < 8; c++) {
      s += `<rect x="${c * SQ}" y="${r * SQ}" width="${SQ}" height="${SQ}" fill="${(r + c) % 2 ? '#b58863' : '#f0d9b5'}"/>`;
    }
    for (let i = 0; i < 8; i++) {
      const light = j => (j % 2 ? '#f0d9b5' : '#b58863');      // couleur lisible sur la case
      s += `<text x="${i * SQ + SQ - 2.5}" y="${8 * SQ - 2.5}" text-anchor="end" font-size="8" font-weight="600"
        fill="${light(i + 7)}" font-family="system-ui, sans-serif">${String.fromCharCode(97 + (flipped ? 7 - i : i))}</text>`;
      s += `<text x="2.5" y="${i * SQ + 9}" font-size="8" font-weight="600" fill="${light(i)}"
        font-family="system-ui, sans-serif">${flipped ? i + 1 : 8 - i}</text>`;
    }
    root.querySelector('.aboard-squares').innerHTML = s;
  }

  function place(el, square) {
    const { x, y } = squareXY(square, flipped);
    el.style.transform = `translate(${x / SQ * 100}%, ${y / SQ * 100}%)`;
  }

  function pieceSvg(piece) {
    const white = piece === piece.toUpperCase();
    return `<svg viewBox="0 0 40 40"><text x="20" y="21" text-anchor="middle" dominant-baseline="central"
      font-size="33" class="${white ? 'pw' : 'pb'}">${GLYPHS[piece.toLowerCase()]}&#xFE0E;</text></svg>`;
  }

  function create(piece, square, fade) {
    const el = document.createElement('div');
    el.className = 'pc' + (fade ? ' entering' : '');
    el.innerHTML = pieceSvg(piece);
    place(el, square);
    layer.appendChild(el);
    if (fade) requestAnimationFrame(() => requestAnimationFrame(() => el.classList.remove('entering')));
    return { el, piece };
  }

  function remove(entry) {
    entry.el.classList.add('leaving');
    setTimeout(() => entry.el.remove(), 220);
  }

  function retype(entry, piece) {
    if (entry.piece !== piece) { entry.piece = piece; entry.el.innerHTML = pieceSvg(piece); }
  }

  const sameColor = (a, b) => a && b && (a === a.toUpperCase()) === (b === b.toUpperCase());

  /**
   * @param fen position à afficher
   * @param opts { flipped, move: {from, to} | null (pièce qui bouge), animate, tint: [cases, couleur],
   *               arrows: [{uci, kind}], badge: {square, classification} }
   */
  function set(fen, opts = {}) {
    const target = fenPieces(fen);
    const animate = opts.animate !== false && flipped === !!opts.flipped;
    root.classList.toggle('no-anim', !animate);
    if (flipped !== !!opts.flipped) { flipped = !!opts.flipped; drawSquares(); }

    const old = placed;
    const next = {};
    const todo = new Set(Object.keys(target));

    // 1. La pièce du coup joué (pas pour le roque : le roi saute de deux colonnes, l'appariement s'en charge)
    const mv = opts.move;
    if (animate && mv && old[mv.from] && sameColor(old[mv.from].piece, target[mv.to]) && target[mv.from] !== old[mv.from].piece
        && !(old[mv.from].piece.toLowerCase() === 'k' && Math.abs(mv.from.charCodeAt(0) - mv.to.charCodeAt(0)) > 1)) {
      const entry = old[mv.from];
      delete old[mv.from];
      if (old[mv.to]) { remove(old[mv.to]); delete old[mv.to]; }
      retype(entry, target[mv.to]);                   // promotion (ou retour au pion)
      entry.el.classList.add('moving');
      setTimeout(() => entry.el.classList.remove('moving'), 260);
      place(entry.el, mv.to);
      next[mv.to] = entry;
      todo.delete(mv.to);
    }
    // 2. Pièces qui ne bougent pas
    for (const sq of [...todo]) {
      if (old[sq] && old[sq].piece === target[sq]) { next[sq] = old[sq]; delete old[sq]; todo.delete(sq); }
    }
    // 3. Les autres : même pièce restée sans case, la plus proche ; sinon une nouvelle pièce
    const dist = (a, b) => Math.abs(a.charCodeAt(0) - b.charCodeAt(0)) + Math.abs(a.charCodeAt(1) - b.charCodeAt(1));
    for (const sq of todo) {
      const candidates = Object.keys(old).filter(o => old[o].piece === target[sq]).sort((a, b) => dist(a, sq) - dist(b, sq));
      if (candidates.length && animate) {
        const entry = old[candidates[0]];
        delete old[candidates[0]];
        place(entry.el, sq);
        next[sq] = entry;
      } else {
        next[sq] = create(target[sq], sq, animate);
      }
    }
    // 4. Pièces disparues (prises)
    Object.values(old).forEach(entry => animate ? remove(entry) : entry.el.remove());
    placed = next;
    if (!animate) Object.entries(placed).forEach(([sq, entry]) => place(entry.el, sq));

    // Cases colorées, flèches, pastille
    root.querySelector('.aboard-tint').innerHTML = (opts.tint ? opts.tint.squares : []).map(sq => {
      const { x, y } = squareXY(sq, flipped);
      return `<rect x="${x}" y="${y}" width="${SQ}" height="${SQ}" fill="${opts.tint.color}"/>`;
    }).join('');
    root.querySelector('.aboard-arrows').innerHTML = arrowsSvg(opts.arrows || [], flipped);
    const b = opts.badge && MOVE_BADGES[opts.badge.classification];
    if (b) {
      const { x, y } = squareXY(opts.badge.square, flipped);
      badgeEl.hidden = false;
      badgeEl.style.left = `${(x + SQ) / 3.2}%`;
      badgeEl.style.top = `${y / 3.2}%`;
      badgeEl.style.background = b.color;
      badgeEl.innerHTML = b.icon || `<span>${b.text}</span>`;
      badgeEl.title = LABELS[opts.badge.classification];
      badgeEl.classList.remove('pop');
      void badgeEl.offsetWidth;                       // relance l'animation d'apparition
      badgeEl.classList.add('pop');
    } else {
      badgeEl.hidden = true;
    }
    requestAnimationFrame(() => root.classList.remove('no-anim'));
  }

  return { set };
}
