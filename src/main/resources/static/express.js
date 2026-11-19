/*
 * Analyse express : les 3 dernières parties d'un pseudo Chess.com, revues coup par coup.
 * Deux « backends » derrière la même interface (expressApi) :
 *  - navigateur : l'API HTTP du serveur Spring (/recent puis /api/analysis) ;
 *  - appli Android : le pont natif window.ChessalizerAndroid (Stockfish embarqué dans l'APK).
 */
const expressApi = window.ChessalizerAndroid ? androidApi(window.ChessalizerAndroid) : httpApi();

function httpApi() {
  async function call(url, options) {
    let res;
    try { res = await fetch(url, options); } catch (e) { throw new Error('Serveur injoignable : l\'application est-elle lancée ?'); }
    const data = await res.json().catch(() => null);
    if (!res.ok) throw new Error(data?.detail || `Erreur ${res.status}`);
    return data;
  }
  return {
    recent: (name, count) => call(`/api/players/${encodeURIComponent(name)}/recent?count=${count}`),
    // le serveur ne donne pas de progression : onProgress n'est pas appelé
    analyse: (pgn, onProgress) => call('/api/analysis', { method: 'POST', headers: { 'Content-Type': 'text/plain' }, body: pgn })
  };
}

/**
 * Pont Android : bridge.call(id, méthode, argument) rend la main tout de suite ; le code natif travaille
 * en arrière-plan puis appelle window.__chessalizerReply(id, ok, json) (et __chessalizerProgress pendant
 * l'analyse).
 */
function androidApi(bridge) {
  const pending = new Map();
  let seq = 0;
  window.__chessalizerReply = (id, ok, payload) => {
    const p = pending.get(id);
    if (!p) return;
    pending.delete(id);
    if (ok) p.resolve(JSON.parse(payload)); else p.reject(new Error(payload));
  };
  window.__chessalizerProgress = (id, done, total) => pending.get(id)?.onProgress?.(done, total);
  function call(method, arg, onProgress) {
    return new Promise((resolve, reject) => {
      const id = ++seq;
      pending.set(id, { resolve, reject, onProgress });
      bridge.call(id, method, String(arg));
    });
  }
  return {
    recent: (name, count) => call('recent', JSON.stringify({ username: name, count })),
    analyse: (pgn, onProgress) => call('analyse', pgn, onProgress)
  };
}

const express = { player: null, games: [], analyses: {}, current: null, review: null };

try { $('express-username').value = localStorage.getItem('chessalizer.username') || ''; } catch (e) { /* ignoré */ }
$('express-go').addEventListener('click', runExpress);
$('express-username').addEventListener('keydown', e => { if (e.key === 'Enter') runExpress(); });

function expressError(msg) {
  $('express-error').textContent = msg;
  $('express-error').style.display = msg ? 'block' : 'none';
}

async function runExpress() {
  const name = $('express-username').value.trim();
  expressError('');
  if (!name) return expressError('Indique un pseudo Chess.com.');
  try { localStorage.setItem('chessalizer.username', name); } catch (e) { /* ignoré */ }
  $('express-go').disabled = true;
  $('express-status').textContent = 'Récupération des parties chez Chess.com…';
  $('express-review').innerHTML = '';
  screen.classList.remove('open');
  try {
    const games = await expressApi.recent(name, 3);
    Object.assign(express, { player: name, games, analyses: {}, current: null, review: null });
    if (!games.length) {
      $('express-status').textContent = 'Aucune partie récente trouvée pour ce pseudo.';
      $('express-games').innerHTML = '';
      return;
    }
    renderExpressGames();
    for (let i = 0; i < games.length; i++) {
      if (express.player !== name) return;                 // une nouvelle recherche a été lancée
      $('express-status').textContent = `Analyse de la partie ${i + 1} / ${games.length} par Stockfish…`;
      express.games[i].state = 'running';
      renderExpressGames();
      try {
        express.analyses[i] = await expressApi.analyse(games[i].pgn, (done, total) => {
          if (express.player === name) $('express-status').textContent = `Analyse de la partie ${i + 1} / ${games.length} par Stockfish : position ${done} / ${total}…`;
        });
        express.games[i].state = 'ready';
      } catch (e) {
        express.games[i].state = 'error';
        express.games[i].error = e.message;
      }
      renderExpressGames();
      if (express.current === null && express.games[i].state === 'ready') openExpressGame(i);
    }
    const ok = express.games.filter(g => g.state === 'ready').length;
    const failed = express.games.find(g => g.state === 'error');
    $('express-status').textContent = `${ok} partie${ok > 1 ? 's' : ''} analysée${ok > 1 ? 's' : ''}`
      + (failed ? ` sur ${games.length}.` : '.');
    if (failed) expressError(`Analyse impossible : ${failed.error}`);
  } catch (e) {
    $('express-status').textContent = '';
    expressError(e.message);
  } finally {
    $('express-go').disabled = false;
  }
}

function renderExpressGames() {
  const states = { running: 'analyse en cours…', ready: '', error: 'échec', undefined: 'en attente' };
  $('express-games').innerHTML = express.games.map((g, i) => `
    <button class="express-game ${express.current === i ? 'active' : ''}" data-game="${i}" ${g.state === 'ready' ? '' : 'disabled'}>
      <span class="badge ${g.outcome}">${OUTCOMES[g.outcome]}</span>
      <span>${COLORS[g.color] === 'Blancs' ? '♔' : '♚'} contre <strong>${esc(g.opponent)}</strong></span>
      <span class="status">${esc(TIME_CLASSES[g.timeClass] || '')} · ${g.date || '?'}${states[g.state] ? ' · ' + states[g.state] : ''}</span>
    </button>`).join('');
  $('express-games').querySelectorAll('button[data-game]').forEach(b =>
    b.addEventListener('click', () => openExpressGame(Number(b.dataset.game))));
}

/*
 * Appli : trois écrans fixes — la liste des parties, puis pour une partie l'onglet Échiquier (plateau + coups,
 * rien ne défile) et l'onglet Bilan (précision, courbe). Le bouton retour d'Android ferme la partie.
 * Navigateur : la partie s'affiche sous la liste, comme avant.
 */
const appMode = document.documentElement.classList.contains('app');
const screen = $('express-screen');

function openExpressGame(i) {
  express.current = i;
  renderExpressGames();
  const g = express.games[i];
  express.review = gameReview($('express-review'), express.analyses[i], { color: g.color, link: g.link, opening: g.opening });
  openingLesson($('express-lesson'), express.analyses[i], { color: g.color, opening: g.opening, onJump: k => {
    express.review.goTo(k);
    if (appMode) setTab('board');
    else screen.querySelector('.review-stage').scrollIntoView({ behavior: 'smooth', block: 'start' });
  } });
  $('express-title').innerHTML = `<span class="badge ${g.outcome}">${OUTCOMES[g.outcome]}</span>
    <span class="screen-name">${COLORS[g.color] === 'Blancs' ? '♔' : '♚'} ${esc(g.opponent)}</span>`;
  screen.classList.add('open');
  if (appMode) {
    if (!history.state?.game) history.pushState({ game: true }, '');   // retour Android = historique de la WebView
    document.body.classList.add('screen-open');
    setTab('board');
  } else if (window.innerWidth <= 760) {
    screen.querySelector('.review-stage').scrollIntoView({ behavior: 'smooth', block: 'start' });
  }
}

function setTab(tab) {
  screen.dataset.tab = tab;
  screen.querySelectorAll('.screen-tabs [data-tab]').forEach(b => b.setAttribute('aria-selected', b.dataset.tab === tab));
  if (tab === 'board') {
    // le bandeau était masqué : on recentre le coup courant
    screen.querySelector('.review-strip .chip.current')?.scrollIntoView({ inline: 'center', block: 'nearest' });
    showSwipeHint();
  } else {
    $(tab === 'lesson' ? 'express-lesson' : 'express-review').scrollTo(0, 0);
    if (tab === 'lesson') {
      // la ligne était masquée : on recentre son coup courant
      screen.querySelector('.lesson-chips .chip.current')?.scrollIntoView({ inline: 'center', block: 'nearest' });
    }
  }
}

/**
 * Première ouverture d'un échiquier dans l'appli : un calque explique le glisser (doigt animé de gauche à droite).
 * Il s'estompe quand on touche « OK » et ne revient plus (mémorisé dans localStorage).
 */
const SWIPE_HINT_KEY = 'chessalizer.swipeHintSeen';
function showSwipeHint() {
  if (!appMode) return;
  try { if (localStorage.getItem(SWIPE_HINT_KEY)) return; } catch (e) { /* stockage indisponible : on montre */ }
  const stage = screen.querySelector('.review-stage');
  if (!stage || stage.querySelector('.swipe-hint')) return;
  const hint = document.createElement('div');
  hint.className = 'swipe-hint';
  hint.innerHTML = `
    <div class="swipe-demo" aria-hidden="true">
      <span class="swipe-arrow">‹</span><span class="swipe-finger"></span><span class="swipe-arrow">›</span>
    </div>
    <p><strong>Glisse le doigt sur l'échiquier</strong></p>
    <p>vers la <strong>gauche</strong> : coup suivant<br>vers la <strong>droite</strong> : coup précédent</p>
    <button class="primary">OK</button>`;
  // le calque ne doit pas faire avancer la partie : on garde ses gestes pour lui
  for (const type of ['pointerdown', 'pointerup']) hint.addEventListener(type, e => e.stopPropagation());
  hint.querySelector('button').addEventListener('click', () => {
    try { localStorage.setItem(SWIPE_HINT_KEY, '1'); } catch (e) { /* ignoré */ }
    hint.classList.add('hiding');
    setTimeout(() => hint.remove(), 400);
  });
  stage.appendChild(hint);
}

function closeExpressGame() {
  document.body.classList.remove('screen-open');
}

screen.querySelectorAll('.screen-tabs [data-tab]').forEach(b => b.addEventListener('click', () => setTab(b.dataset.tab)));
$('express-back').addEventListener('click', () => history.state?.game ? history.back() : closeExpressGame());
window.addEventListener('popstate', () => { if (!history.state?.game) closeExpressGame(); });
// Bilan : toucher la courbe amène à ce coup sur l'échiquier. Capture : la revue redessine la courbe pendant le clic ;
// changement d'onglet après coup, sinon la courbe est déjà masquée quand la revue mesure où l'on a touché.
$('express-review').addEventListener('click', e => {
  if (appMode && e.target.closest('.review-graph svg')) setTimeout(() => setTab('board'));
}, true);

document.addEventListener('keydown', e => {
  const el = document.activeElement;
  // seuls les champs de saisie gardent les flèches (une case à cocher ou un bouton ne doit pas bloquer)
  const typing = el && (el.tagName === 'TEXTAREA' || el.tagName === 'SELECT'
      || (el.tagName === 'INPUT' && !['checkbox', 'radio', 'button', 'submit'].includes(el.type)));
  if (!express.review || typing) return;
  const keys = { ArrowLeft: -1, ArrowRight: 1, Home: -Infinity, End: Infinity };
  if (!(e.key in keys)) return;
  if (!screen.classList.contains('open') || (appMode && !document.body.classList.contains('screen-open'))) return;
  e.preventDefault();
  express.review.step(keys[e.key]);
});
