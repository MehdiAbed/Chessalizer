/*
 * Revue d'une partie analysée (page express et appli Android), pensée d'abord pour le téléphone :
 * grand échiquier animé avec la pastille de qualité du coup (comme Chess.com), glisser à gauche / à droite
 * pour avancer / reculer, deux gros boutons ◀ ▶ (pas de « Début » / « Fin » juste à côté : trop facile à
 * toucher par erreur), bandeau des coups, précision, courbe cliquable. Utilise board.js.
 */

/** Renvoie { step(delta) } pour le clavier (±1, ±Infinity pour le début / la fin) et { goTo(k) } (k-ième demi-coup). */
function gameReview(container, data, options = {}) {
  const moves = data.moves;
  const n = moves.length;
  const h = data.headers || {};
  let k = 0;                                   // 0 = position de départ, k = après le k-ième demi-coup
  let shown = 0;                               // position réellement affichée (k - 1 avec « meilleur coup »)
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
  const moveNo = m => `${Math.ceil(m.ply / 2)}${m.color === 'WHITE' ? '.' : '…'}`;

  container.innerHTML = `
    <div class="review">
      <div class="review-left">
        <div class="review-stage">
          <div class="player-bar" data-pos="top"></div>
          <div class="review-board-row">
            <div class="evalbar"><div class="evalbar-fill"></div><span class="evalbar-text"></span></div>
            <div class="review-board"></div>
          </div>
          <div class="player-bar" data-pos="bottom"></div>
        </div>
        <div class="review-strip" aria-label="Coups"></div>
        <div class="review-info"></div>
        <div class="review-nav">
          <button data-act="prev" class="nav-big" aria-label="Coup précédent">◀</button>
          <button data-act="next" class="nav-big" aria-label="Coup suivant">▶</button>
        </div>
        <div class="review-tools">
          <label class="status"><input type="checkbox" data-act="best"> montrer le meilleur coup</label>
          <span class="spacer"></span>
          <button data-act="flip" title="Retourner l'échiquier">⟲ Retourner</button>
        </div>
        <p class="hint">Glisse le doigt sur l'échiquier : vers la gauche pour le coup suivant, vers la droite pour le précédent.</p>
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
        <div class="review-moves"></div>
      </div>
    </div>
    <div class="review-graph"></div>
    <div class="row" style="margin:6px 0 0">
      ${options.link ? `<a class="button-link" href="${esc(options.link)}" target="_blank" rel="noopener">Voir la partie sur Chess.com</a>` : ''}
    </div>`;

  const q = sel => container.querySelector(sel);
  const board = animatedBoard(q('.review-board'));

  // Coups : liste en colonnes (grand écran) et bandeau défilant (téléphone)
  const symbol = m => {
    const s = SYMBOLS[m.classification];
    return s ? `<sup style="color:${s.color}">${s.text}</sup>` : '';
  };
  const rows = [];
  for (let i = 0; i < n; i += 2) {
    const cell = j => j >= n ? '<span></span>'
      : `<span class="mv ${moves[j].book ? 'book' : ''}" data-k="${j + 1}">${esc(moves[j].san)}${symbol(moves[j])}</span>`;
    rows.push(`<div class="mv-row"><span class="mv-num">${i / 2 + 1}.</span>${cell(i)}${cell(i + 1)}</div>`);
  }
  q('.review-moves').innerHTML = rows.join('');
  q('.review-strip').innerHTML = `<span class="chip" data-k="0">Début</span>` + moves.map((m, j) =>
    `<span class="chip ${m.book ? 'book' : ''}" data-k="${j + 1}">${m.color === 'WHITE' ? `<b>${moveNo(m)}</b> ` : ''}${esc(m.san)}${symbol(m)}</span>`).join('');
  for (const list of [q('.review-moves'), q('.review-strip')]) {
    list.addEventListener('click', e => {
      const el = e.target.closest('[data-k]');
      if (el) go(Number(el.dataset.k));
    });
  }

  q('[data-act="prev"]').addEventListener('click', () => go(k - 1));
  q('[data-act="next"]').addEventListener('click', () => go(k + 1));
  q('[data-act="flip"]').addEventListener('click', () => { flipped = !flipped; draw(false); });
  q('[data-act="best"]').addEventListener('change', e => { showBest = e.target.checked; draw(); });

  // Glisser sur l'échiquier : un geste franchement horizontal = un coup ; le défilement vertical reste libre
  let touch = null;
  const stage = q('.review-stage');
  stage.addEventListener('pointerdown', e => { touch = { x: e.clientX, y: e.clientY, id: e.pointerId }; });
  stage.addEventListener('pointerup', e => {
    if (!touch || touch.id !== e.pointerId) return;
    const dx = e.clientX - touch.x, dy = e.clientY - touch.y;
    touch = null;
    if (Math.abs(dx) >= 35 && Math.abs(dx) > 1.5 * Math.abs(dy)) go(k + (dx < 0 ? 1 : -1));
  });
  stage.addEventListener('pointercancel', () => { touch = null; });

  function go(i) {
    const target = Math.max(0, Math.min(n, i));
    if (target === k) return;
    k = target;
    draw();
  }

  function playerBar(color) {
    const name = color === 'WHITE' ? h.white : h.black;
    const elo = color === 'WHITE' ? h.whiteElo : h.blackElo;
    const you = options.color === color ? ' <span class="status">(toi)</span>' : '';
    const turn = (k % 2 === 0) === (color === 'WHITE') && k < n ? ' <span class="turn-dot" title="Trait"></span>' : '';
    return `<span>${color === 'WHITE' ? '♔' : '♚'} <strong>${esc(name || COLORS[color])}</strong>${elo ? ` (${esc(elo)})` : ''}${you}${turn}</span>`;
  }

  function draw(animate = true) {
    const last = k > 0 ? moves[k - 1] : null;
    const canShowBest = last && last.bestUci && last.bestUci !== last.uci && !last.book;
    const before = shown;
    const opts = { flipped, animate };
    if (showBest && canShowBest) {
      shown = k - 1;                                           // position avant le coup : coup joué + meilleur coup
      opts.arrows = [{ uci: last.uci, kind: 'played' }, { uci: last.bestUci, kind: 'best' }];
    } else {
      shown = k;
      if (last) {
        const b = MOVE_BADGES[last.classification];
        opts.tint = { squares: [last.uci.slice(0, 2), last.uci.slice(2, 4)], color: b ? b.tint : 'rgba(205,210,106,.55)' };
        opts.badge = { square: last.uci.slice(2, 4), classification: last.classification };
      }
    }
    // un seul demi-coup d'écart : on sait quelle pièce bouge, dans un sens ou dans l'autre
    if (shown === before + 1) opts.move = { from: moves[before].uci.slice(0, 2), to: moves[before].uci.slice(2, 4) };
    else if (shown === before - 1) opts.move = { from: moves[shown].uci.slice(2, 4), to: moves[shown].uci.slice(0, 2) };
    board.set(position(shown), opts);

    q('[data-pos="top"]').innerHTML = playerBar(flipped ? 'WHITE' : 'BLACK');
    q('[data-pos="bottom"]').innerHTML = playerBar(flipped ? 'BLACK' : 'WHITE');

    // Barre d'évaluation (chances de gain des Blancs)
    const cp = whiteCp(k);
    const fill = q('.evalbar-fill');
    fill.style.height = winPercent(cp) + '%';
    fill.style.top = flipped ? '0' : 'auto';
    fill.style.bottom = flipped ? 'auto' : '0';
    q('.evalbar-text').textContent = Math.abs(cp) >= 1000 ? 'mat' : (cp > 0 ? '+' : '') + (cp / 100).toFixed(1);
    q('.evalbar-text').className = 'evalbar-text ' + ((cp >= 0) !== flipped ? 'bottom' : 'top');

    // Le coup en une ou deux lignes
    let info;
    if (!last) {
      info = `<div class="info-line"><span class="status">Position de départ : glisse vers la gauche ou touche ▶.</span>
        <span class="spacer"></span><span class="status">0 / ${n}</span></div>`;
    } else {
      const best = last.book ? ''
        : last.bestUci === last.uci ? '<span class="status">C\'était le meilleur coup.</span>'
        : last.bestSan ? `<span>Meilleur : <strong style="color:var(--best)">${esc(last.bestSan)}</strong></span>` : '';
      info = `<div class="info-line"><span class="san-cell">${moveNo(last)} ${esc(last.san)}</span>
        <span class="badge ${last.classification}">${LABELS[last.classification]}</span>
        ${last.book || !(last.cpLoss > 0) ? '' : `<span class="status">−${(last.cpLoss / 100).toFixed(2).replace('.', ',')}</span>`}
        <span class="spacer"></span><span class="status">${k} / ${n}</span></div>
        ${best ? `<div class="info-line">${best}</div>` : ''}`;
    }
    q('.review-info').innerHTML = info;
    q('[data-act="prev"]').disabled = k === 0;
    q('[data-act="next"]').disabled = k === n;

    // Coup courant dans la liste et dans le bandeau (centré)
    container.querySelectorAll('[data-k].current').forEach(el => el.classList.remove('current'));
    container.querySelectorAll(`[data-k="${k}"]`).forEach(el => el.classList.add('current'));
    const list = q('.review-moves'), row = list.querySelector(`[data-k="${k}"]`);
    if (row && list.clientHeight) {
      const top = row.offsetTop - list.offsetTop;
      if (top < list.scrollTop || top > list.scrollTop + list.clientHeight - 30) list.scrollTop = top - list.clientHeight / 2;
    }
    const strip = q('.review-strip'), chip = strip.querySelector(`[data-k="${k}"]`);
    if (chip && strip.clientWidth) {
      strip.scrollTo({ left: chip.offsetLeft - strip.clientWidth / 2 + chip.offsetWidth / 2, behavior: 'smooth' });
    }
    q('.review-graph').innerHTML = reviewGraph(moves, k);
    q('.review-graph svg').addEventListener('click', e => {
      const box = e.currentTarget.getBoundingClientRect();
      go(Math.round((e.clientX - box.left) / box.width * n));
    });
  }

  draw(false);
  return { step: d => go(Number.isFinite(d) ? k + d : (d < 0 ? 0 : n)), goTo: go };
}
