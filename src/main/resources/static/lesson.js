/*
 * Leçon d'ouverture d'une partie analysée (onglet « Ouverture » de l'appli, sous la revue sur le web) :
 *  1. la ligne théorique jouée, à rejouer coup par coup, jusqu'à l'endroit où la partie en est sortie
 *     (coup joué en rouge, coups théoriques en vert) ;
 *  2. les erreurs du joueur dans l'ouverture, avec le coup qu'il fallait jouer ;
 *  3. un exercice pour mémoriser : dans chaque position clé, toucher la pièce puis la case d'arrivée.
 * Utilise board.js (animatedBoard, boardSvg, fenPieces).
 */

/** Position (champ des pièces seulement) après un coup UCI : roque, prise en passant et promotion compris. */
function fenAfterUci(fen, uci) {
  const map = fenPieces(fen);
  const from = uci.slice(0, 2), to = uci.slice(2, 4);
  const piece = map[from];
  if (!piece) return fen;
  delete map[from];
  const df = to.charCodeAt(0) - from.charCodeAt(0);
  if (piece.toLowerCase() === 'k' && Math.abs(df) === 2) {           // roque : la tour saute par-dessus le roi
    const rank = from[1];
    const rookFrom = (df > 0 ? 'h' : 'a') + rank, rookTo = (df > 0 ? 'f' : 'd') + rank;
    map[rookTo] = map[rookFrom];
    delete map[rookFrom];
  }
  if (piece.toLowerCase() === 'p' && df !== 0 && !map[to]) delete map[to[0] + from[1]];   // en passant
  map[to] = uci.length > 4 ? (piece === 'P' ? uci[4].toUpperCase() : uci[4].toLowerCase()) : piece;
  const rows = [];
  for (let rank = 8; rank >= 1; rank--) {
    let row = '', empty = 0;
    for (let f = 0; f < 8; f++) {
      const p = map[String.fromCharCode(97 + f) + rank];
      if (!p) { empty++; continue; }
      if (empty) { row += empty; empty = 0; }
      row += p;
    }
    rows.push(row + (empty || ''));
  }
  return rows.join('/') + ' w - - 0 1';
}

/**
 * @param options { color: 'WHITE' | 'BLACK' (le joueur), opening: nom de secours, onJump(k): aller au k-ième
 *                  demi-coup dans la revue }
 */
function openingLesson(container, data, options = {}) {
  const moves = data.moves;
  const n = moves.length;
  const me = options.color === 'BLACK' ? 'BLACK' : 'WHITE';
  const flipped = me === 'BLACK';
  const book = Math.min(data.bookMoves || 0, n);                       // demi-coups théoriques
  const exit = book < n ? moves[book] : null;                           // premier coup hors théorie
  const theory = data.theory || [];
  const fenAfter = i => i + 1 < n ? moves[i + 1].fen : data.finalFen;
  const moveNo = m => `${Math.ceil(m.ply / 2)}${m.color === 'WHITE' ? '.' : '…'}`;
  const cp = c => (c / 100).toFixed(1).replace('.', ',');
  const list = sans => sans.map(s => `<strong>${esc(s)}</strong>`).join(sans.length > 2 ? ', ' : ' ou ')
    .replace(/, ([^,]*)$/, ' ou $1');
  const openingName = data.opening ? data.opening.name : (options.opening || 'Ouverture inconnue');

  // Erreurs du joueur pendant l'ouverture (phase OPENING, hors théorie) : les 5 plus coûteuses, dans l'ordre
  const mistakes = moves
    .filter(m => m.color === me && !m.book && m.phase === 'OPENING' && m.bestUci && m.bestUci !== m.uci
      && ['INACCURACY', 'MISTAKE', 'BLUNDER'].includes(m.classification))
    .sort((a, b) => b.cpLoss - a.cpLoss).slice(0, 5).sort((a, b) => a.ply - b.ply);

  // Exercice : mes coups de la ligne, la sortie de théorie si c'est moi, puis mes erreurs
  const quiz = [];
  for (let i = 0; i < book; i++) {
    const m = moves[i];
    if (m.color !== me) continue;
    quiz.push({ i, accept: [m.uci], answer: m.san, prompt: `${moveNo(m)} Dans ta ligne, quel coup théorique joues-tu ?` });
  }
  if (exit && exit.color === me && (theory.length || exit.bestUci)) {
    const accept = theory.length ? theory.map(t => t.uci) : [exit.bestUci];
    quiz.push({ i: book, accept, answer: theory.length ? theory.map(t => t.san).join(' / ') : exit.bestSan,
      prompt: `${moveNo(exit)} C'est ici que tu as quitté la théorie (avec ${esc(exit.san)}). Quel coup la prolonge ?` });
  }
  for (const m of mistakes) {
    if (m === exit && theory.length) continue;                         // déjà demandé juste au-dessus
    quiz.push({ i: m.ply - 1, accept: [m.bestUci], answer: m.bestSan,
      prompt: `${moveNo(m)} Tu as joué ${esc(m.san)} (${LABELS[m.classification].toLowerCase()}). Trouve mieux.` });
  }

  // ---------------------------------------------------------------- résumé
  let summary;
  if (!book) {
    summary = 'La partie n\'est pas entrée dans la théorie connue : pas de ligne à retenir, mais les erreurs ci-dessous restent utiles.';
  } else if (!exit) {
    summary = `La partie est restée dans la théorie jusqu'au bout (${book} demi-coups).`;
  } else if (exit.color === me) {
    summary = `Vous êtes restés dans la théorie pendant ${book} demi-coup${book > 1 ? 's' : ''}. C'est <strong>toi</strong> qui en es sorti, au coup ${moveNo(exit)} ${esc(exit.san)}`
      + (theory.length ? ` ; la théorie continuait avec ${list(theory.map(t => t.san))}.` : '.');
  } else {
    const reply = moves[book + 1];
    summary = `Vous êtes restés dans la théorie pendant ${book} demi-coup${book > 1 ? 's' : ''}. C'est <strong>ton adversaire</strong> qui en est sorti, au coup ${moveNo(exit)} ${esc(exit.san)}`
      + (theory.length ? ` (la théorie : ${list(theory.map(t => t.san))})` : '')
      + (reply && reply.bestSan ? `. La meilleure réponse était ${list([reply.bestSan])}${reply.bestUci === reply.uci ? ', et tu l\'as trouvée.' : `, tu as joué ${esc(reply.san)}.`}` : '.');
  }

  container.innerHTML = `
    <div class="lesson">
      <section class="lesson-head">
        ${data.opening?.eco ? `<span class="lesson-eco">${esc(data.opening.eco)}</span>` : ''}
        <h2>${esc(openingName)}</h2>
        <p class="status">Tu avais les ${me === 'WHITE' ? 'Blancs' : 'Noirs'}.</p>
        <p>${summary}</p>
      </section>

      ${book ? `<section class="lesson-part">
        <h3><span class="step">1</span> La ligne à retenir</h3>
        <div class="lesson-board" data-board="line"></div>
        <div class="lesson-caption" data-line="caption"></div>
        <div class="lesson-chips" data-line="chips"></div>
        <div class="lesson-nav"><button data-line="prev" aria-label="Coup précédent">◀</button><button data-line="next" aria-label="Coup suivant">▶</button></div>
      </section>` : ''}

      <section class="lesson-part">
        <h3><span class="step">${book ? 2 : 1}</span> Ce qu'il fallait jouer</h3>
        ${mistakes.length ? mistakes.map(m => `
          <div class="lesson-mistake">
            <div class="lesson-mini">${boardSvg(m.fen, flipped, [{ uci: m.uci, kind: 'played' }, { uci: m.bestUci, kind: 'best' }])}</div>
            <div class="lesson-mistake-text">
              <div><span class="san-cell">${moveNo(m)} ${esc(m.san)}</span> <span class="badge ${m.classification}">${LABELS[m.classification]}</span></div>
              <div class="status">perd ${cp(m.cpLoss)} pion${m.cpLoss >= 200 ? 's' : ''}</div>
              <div>Mieux : <strong style="color:var(--best)">${esc(m.bestSan)}</strong></div>
              ${options.onJump ? `<button class="lesson-jump" data-k="${m.ply}">Voir dans la partie</button>` : ''}
            </div>
          </div>`).join('')
        : `<p class="status">Aucune imprécision de ta part dans l'ouverture. Bravo !</p>`}
      </section>

      ${quiz.length ? `<section class="lesson-part">
        <h3><span class="step">${book ? 3 : 2}</span> Entraîne-toi</h3>
        <p class="status">Touche la pièce, puis sa case d'arrivée.</p>
        <div class="lesson-progress" data-quiz="progress"></div>
        <div class="lesson-prompt" data-quiz="prompt"></div>
        <div class="lesson-board" data-board="quiz"></div>
        <div class="lesson-feedback" data-quiz="feedback"></div>
        <div class="lesson-nav"><button data-quiz="reveal">Voir la réponse</button><button class="primary" data-quiz="next">Suivant ▶</button></div>
      </section>` : ''}
    </div>`;

  const q = sel => container.querySelector(sel);
  container.querySelectorAll('.lesson-jump').forEach(b => b.addEventListener('click', () => options.onJump(Number(b.dataset.k))));

  // ---------------------------------------------------------------- 1. la ligne
  if (book) {
    const board = animatedBoard(q('[data-board="line"]'));
    const last = exit ? book + 1 : book;                                // étape « sortie » en plus
    let step = 0, shown = 0;
    q('[data-line="chips"]').innerHTML = `<span class="chip" data-s="0">Départ</span>` + moves.slice(0, book).map((m, j) =>
      `<span class="chip ${m.color === me ? 'mine' : ''}" data-s="${j + 1}">${m.color === 'WHITE' ? `<b>${moveNo(m)}</b> ` : ''}${esc(m.san)}</span>`).join('')
      + (exit ? `<span class="chip exit" data-s="${book + 1}">${exit.color === 'WHITE' ? `<b>${moveNo(exit)}</b> ` : ''}${esc(exit.san)} ✗</span>` : '');
    q('[data-line="chips"]').addEventListener('click', e => {
      const el = e.target.closest('[data-s]');
      if (el) goLine(Number(el.dataset.s));
    });
    q('[data-line="prev"]').addEventListener('click', () => goLine(step - 1));
    q('[data-line="next"]').addEventListener('click', () => goLine(step + 1));

    function goLine(s, animate = true) {
      step = Math.max(0, Math.min(last, s));
      const pos = Math.min(step, book);                                 // la sortie se montre avant le coup
      const opts = { flipped, animate };
      if (pos === shown + 1) opts.move = { from: moves[shown].uci.slice(0, 2), to: moves[shown].uci.slice(2, 4) };
      else if (pos === shown - 1) opts.move = { from: moves[pos].uci.slice(2, 4), to: moves[pos].uci.slice(0, 2) };
      let caption;
      if (step > book) {
        opts.arrows = [{ uci: exit.uci, kind: 'played' }, ...theory.map(t => ({ uci: t.uci, kind: 'best' }))];
        caption = `${exit.color === me ? 'Ici <strong>tu</strong> as joué' : 'Ici ton adversaire a joué'} <span class="played">${esc(exit.san)}</span> et la partie a quitté la théorie.`
          + (theory.length ? ` En vert, ce que la théorie joue : ${list(theory.map(t => t.san))}.` : '');
      } else if (pos > 0) {
        const m = moves[pos - 1];
        opts.badge = { square: m.uci.slice(2, 4), classification: 'BOOK' };
        opts.tint = { squares: [m.uci.slice(0, 2), m.uci.slice(2, 4)], color: MOVE_BADGES.BOOK.tint };
        caption = `<span class="san-cell">${moveNo(m)} ${esc(m.san)}</span> — ${m.color === me ? '<strong>ton coup</strong> à retenir' : 'coup de l\'adversaire'}`
          + (pos === book && !exit ? ' · fin de la ligne' : '');
      } else {
        caption = 'Position de départ : avance avec ▶ pour rejouer la ligne.';
      }
      shown = pos;
      board.set(pos === 0 ? moves[0].fen : (pos < n ? moves[pos].fen : data.finalFen), opts);
      q('[data-line="caption"]').innerHTML = caption;
      q('[data-line="prev"]').disabled = step === 0;
      q('[data-line="next"]').disabled = step === last;
      const chips = q('[data-line="chips"]');
      chips.querySelectorAll('.current').forEach(c => c.classList.remove('current'));
      const chip = chips.querySelector(`[data-s="${step}"]`);
      chip.classList.add('current');
      if (chips.clientWidth) chips.scrollTo({ left: chip.offsetLeft - chips.clientWidth / 2 + chip.offsetWidth / 2, behavior: 'smooth' });
    }
    goLine(0, false);
  }

  // ---------------------------------------------------------------- 3. l'exercice
  if (quiz.length) {
    const board = animatedBoard(q('[data-board="quiz"]'));
    let index = 0, selected = null, tries = 0, solved = false, score = 0;

    function showItem(animate = false) {
      const item = quiz[index];
      selected = null; tries = 0; solved = false;
      board.set(moves[item.i].fen, { flipped, animate });
      q('[data-quiz="progress"]').innerHTML = quiz.map((_, j) => `<span class="${j < index ? 'done' : j === index ? 'now' : ''}"></span>`).join('');
      q('[data-quiz="prompt"]').innerHTML = item.prompt;
      q('[data-quiz="feedback"]').innerHTML = '';
      q('[data-quiz="feedback"]').className = 'lesson-feedback';
      q('[data-quiz="reveal"]').disabled = false;
      q('[data-quiz="next"]').textContent = index === quiz.length - 1 ? 'Terminer' : 'Suivant ▶';
      q('[data-quiz="next"]').disabled = true;
    }

    function feedback(text, kind) {
      const el = q('[data-quiz="feedback"]');
      el.innerHTML = text;
      el.className = 'lesson-feedback ' + kind;
    }

    function finish(uci, firstTry) {
      const item = quiz[index];
      solved = true;
      if (firstTry) score++;
      board.set(fenAfterUci(moves[item.i].fen, uci), {
        flipped, move: { from: uci.slice(0, 2), to: uci.slice(2, 4) },
        tint: { squares: [uci.slice(0, 2), uci.slice(2, 4)], color: MOVE_BADGES.BEST.tint },
        badge: firstTry ? { square: uci.slice(2, 4), classification: 'BEST' } : null
      });
      q('[data-quiz="reveal"]').disabled = true;
      q('[data-quiz="next"]').disabled = false;
    }

    q('[data-board="quiz"]').addEventListener('click', e => {
      const item = quiz[index];
      if (solved) return;
      const box = e.currentTarget.getBoundingClientRect();
      const x = Math.floor((e.clientX - box.left) / box.width * 8), y = Math.floor((e.clientY - box.top) / box.height * 8);
      if (x < 0 || x > 7 || y < 0 || y > 7) return;
      const square = String.fromCharCode(97 + (flipped ? 7 - x : x)) + (flipped ? y + 1 : 8 - y);
      const piece = fenPieces(moves[item.i].fen)[square];
      const mine = piece && (piece === piece.toUpperCase()) === (me === 'WHITE');
      if (mine || !selected) {                                         // (re)choisir une pièce
        selected = mine && square !== selected ? square : null;
        board.set(moves[item.i].fen, { flipped, animate: false,
          tint: selected ? { squares: [selected], color: 'rgba(255,214,10,.55)' } : null });
        return;
      }
      const found = item.accept.find(u => u.startsWith(selected + square));
      if (found) {
        finish(found, tries === 0);
        feedback(tries === 0 ? `✓ Bravo, c'est bien ça !` : `✓ Oui, c'est ça.`, 'good');
        return;
      }
      tries++;
      selected = null;
      board.set(moves[item.i].fen, { flipped, animate: false, tint: { squares: [square], color: 'rgba(208,57,43,.5)' } });
      feedback(tries >= 2 ? '✗ Toujours pas. Tu peux voir la réponse.' : '✗ Pas ce coup-là, réessaie.', 'bad');
    });

    q('[data-quiz="reveal"]').addEventListener('click', () => {
      const item = quiz[index];
      if (solved) return;
      solved = true;                                                   // pas de point pour cette position
      board.set(moves[item.i].fen, { flipped, animate: false, arrows: item.accept.map(u => ({ uci: u, kind: 'best' })) });
      feedback(`La réponse : <strong>${esc(item.answer)}</strong> (flèche verte).`, 'reveal');
      q('[data-quiz="reveal"]').disabled = true;
      q('[data-quiz="next"]').disabled = false;
    });

    let finished = false;
    q('[data-quiz="next"]').addEventListener('click', () => {
      if (finished) { finished = false; index = 0; score = 0; showItem(); return; }
      if (index < quiz.length - 1) { index++; showItem(); return; }
      finished = true;
      q('[data-quiz="progress"]').innerHTML = quiz.map(() => '<span class="done"></span>').join('');
      q('[data-quiz="prompt"]').innerHTML = `<strong>Terminé : ${score} / ${quiz.length} du premier coup.</strong>`
        + (score === quiz.length ? ' Ligne mémorisée !' : ' Recommence pour bien la retenir.');
      feedback('', '');
      q('[data-quiz="next"]').textContent = 'Recommencer';
      q('[data-quiz="reveal"]').disabled = true;
    });

    showItem();
  }
}
