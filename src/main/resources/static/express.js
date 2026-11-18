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
    $('express-status').textContent = `${games.length} partie${games.length > 1 ? 's' : ''} analysée${games.length > 1 ? 's' : ''}.`;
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

function openExpressGame(i) {
  express.current = i;
  renderExpressGames();
  const g = express.games[i];
  express.review = gameReview($('express-review'), express.analyses[i], { color: g.color, link: g.link, opening: g.opening });
}

document.addEventListener('keydown', e => {
  const el = document.activeElement;
  // seuls les champs de saisie gardent les flèches (une case à cocher ou un bouton ne doit pas bloquer)
  const typing = el && (el.tagName === 'TEXTAREA' || el.tagName === 'SELECT'
      || (el.tagName === 'INPUT' && !['checkbox', 'radio', 'button', 'submit'].includes(el.type)));
  if (!express.review || typing) return;
  const keys = { ArrowLeft: -1, ArrowRight: 1, Home: -Infinity, End: Infinity };
  if (!(e.key in keys)) return;
  if (!$('express-review').getBoundingClientRect().height) return;
  e.preventDefault();
  express.review.step(keys[e.key]);
});
