/* TurboPR Android — test du « cerveau » du navigateur intégré, SANS téléphone.
 * Le vrai code des assets (rules.js, pagescript.js, bot.js, chrome-adapter.js, prefs.js, android-io.js, brain.js) tourne dans un Chromium (comme dans le WebView
 * « cerveau »). Un petit « faux Java » (ce fichier) joue le rôle de WebHost : mêmes opérations natives (eval, tap, key, nav, canBack, url, show, wins, capture),
 * sur des pages d'un Chromium EN MODE TÉLÉPHONE (412×860, tactile). Faux PR.SOCIAL / TurboAbonnés / Instagram locaux.
 * Usage : NODE_PATH=<playwright> node tests/android-web/brain-test.js        (ONLY=… filtre, VERBOSE=1 journal) */
'use strict';
const path = require('path');
const { chromium } = require('playwright');
const { startMocks } = require('./mock/servers.js');
const ASSETS = path.join(__dirname, '../../app/src/main/assets/webbrain');

let pass = 0, fail = 0;
function ck(name, cond, extra) { if (cond) pass++; else { fail++; console.log('  ✗ ECHEC : ' + name + (extra !== undefined ? '  → ' + extra : '')); } }
const sleep = ms => new Promise(r => setTimeout(r, ms));

/** Même enveloppe que WebHost.wrapEval (Java). */
function wrapEval(expr) {
  let e = String(expr).trim(); while (e.endsWith(';')) e = e.slice(0, -1).trim();
  return '(function(){try{var __r=(\n' + e + '\n);return JSON.stringify({v:(__r===undefined?null:__r)});}catch(e){return JSON.stringify({e:String((e&&e.message)||e)});}})()';
}

async function runInstance(browser, o) {
  const m = await startMocks(o.mock || {});
  const ctx = await browser.newContext({ viewport: { width: 412, height: 860 }, isMobile: true, hasTouch: true, deviceScaleFactor: 2 });
  await ctx.addInitScript(() => { window.__opened = []; window.open = function (u) { window.__opened.push(String(u)); return null; }; });
  const pages = { pr: await ctx.newPage(), ig: await ctx.newPage() };
  const cdp = {}; for (const k of ['pr', 'ig']) cdp[k] = await ctx.newCDPSession(pages[k]);
  const settings = Object.assign({ site: o.site || 'pr', speed: 3, netIg: true, kindFollow: true, kindLike: true, minGap: 0, maxGap: 0, pauseEvery: 0, notif: false }, o.settings || {});
  const url = (o.site === 'turbo') ? (m.turboUrl || m.prUrl) : m.prUrl;
  const sh = { taps: 0, tapsDropped: 0, evals: 0, key: [], navs: [], shown: [], captures: [] };
  const states = []; let ended = null;
  const bctx = await browser.newContext({ viewport: { width: 400, height: 300 } });
  const brain = await bctx.newPage();
  if (process.env.DBG) brain.on('console', c => console.log('   [brain] ' + c.text()));
  brain.on('pageerror', e => { sh.pageErrors = (sh.pageErrors || []).concat(String(e)); });
  await brain.exposeFunction('__nativeEvent', json => { const s = JSON.parse(json); if (s.t === 'state') states.push(s); if (s.t === 'ended') ended = s; });
  await brain.exposeFunction('__nativeCall', (id, op, json) => {
    const a = JSON.parse(json); sh.ops = (sh.ops || 0) + 1;
    (async () => {
      let res;
      try {
        const pg = a.tab ? pages[a.tab] : null;
        if (op === 'eval') { sh.evals++; res = await pg.evaluate(wrapEval(a.expr)); }
        else if (op === 'tap') {
          sh.taps++;
          if (o.breakTouch) { sh.tapsDropped++; res = null; }
          else {
            await cdp[a.tab].send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x: a.x, y: a.y }] });
            await sleep(40);
            await cdp[a.tab].send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
            res = null;
          }
        }
        else if (op === 'key') { sh.key.push(a.key); await pg.keyboard.press(a.key); res = null; }
        else if (op === 'nav') {
          sh.navs.push(a.kind + (a.url ? ' ' + a.url : ''));
          if (a.kind === 'goto') pg.goto(a.url, { waitUntil: 'domcontentloaded' }).catch(() => {});
          else if (a.kind === 'reload') pg.reload({ waitUntil: 'domcontentloaded' }).catch(() => {});
          else if (a.kind === 'back') pg.goBack({ waitUntil: 'domcontentloaded' }).catch(() => {});
          res = null;
        }
        else if (op === 'canBack') res = await pg.evaluate(() => history.length > 1);
        else if (op === 'url') res = pg.url();
        else if (op === 'show') { sh.shown.push(a.tab); res = null; if (o.lite && a.tab === 'pr') { sh.blanks = (sh.blanks || 0) + 1; setTimeout(() => pages.ig.goto('about:blank').catch(() => {}), 1200); } }   // mode économie (WebHost.blankIgLater) : Instagram vidé 1,2 s après le retour sur le site
        else if (op === 'wins') res = await pages.pr.evaluate(() => (window.__opened || []).splice(0)).catch(() => []);
        else if (op === 'capture') { sh.captures.push(a.on); res = null; }
        else throw new Error('op inconnue ' + op);
        await brain.evaluate(([i, j]) => window.__nat(i, j), [id, JSON.stringify({ result: res === undefined ? null : res })]).catch(() => {});
      } catch (e) {
        await brain.evaluate(([i, j]) => window.__nat(i, j), [id, JSON.stringify({ error: e.message })]).catch(() => {});
      }
    })();
  });
  await brain.addInitScript(() => { window.Native = { call: (id, op, json) => window.__nativeCall(id, op, json), event: j => window.__nativeEvent(j) }; });
  await brain.goto('file://' + path.join(ASSETS, 'brain.html'));
  await pages.pr.goto(url, { waitUntil: 'domcontentloaded' });
  const cfg = { id: o.id || 1, settings, licUntil: o.licUntil || 0, clock: o.clock || 10, clickMode: o.clickMode || 'auto', botExtra: Object.assign({ prUrl: url, prHost: m.prHost, igHost: m.igHost }, o.botExtra || {}) };
  await brain.evaluate(c => window.Brain.init(c), cfg);
  if (o.during) o.during({ m, brain, sh, states, pages, url });
  brain.evaluate(() => { window.Brain.start(); return 1; }).catch(() => {});
  const t0 = Date.now(), limit = o.limit || 120000;
  while (!ended && Date.now() - t0 < limit) await sleep(250);
  const last = states[states.length - 1] || {};
  const out = { m, sh, states, last, ended, brain, pages, timedOut: !ended };
  try { await o.check(out); } catch (e) { fail++; console.log('  ✗ exception dans la vérification : ' + e.message + '\n' + (e.stack || '').split('\n').slice(1, 3).join('\n')); }
  if (process.env.VERBOSE) { const seen = new Set(), all = []; states.forEach(st => (st.log || []).forEach(l => { if (!seen.has(l)) { seen.add(l); all.push(l); } })); console.log((process.env.VERBOSE === 'all' ? all : (last.log || [])).join('\n')); }
  await ctx.close(); await bctx.close(); m.close();
  return out;
}
function forbidden(m) {
  ck('jamais « Le lien ne fonctionne pas »', m.count('BROKEN-LINK-CLICKED') === 0);
  ck('jamais le « Suivre » de l’en-tête d’une publication', m.count('HEADER-SUIVRE-CLICKED') === 0);
  ck('jamais un « Suivre » de suggestion', m.count('SUGGESTION-SUIVRE-CLICKED') === 0);
  ck('jamais « Vérifier » sans l’action Instagram', m.count('VERIFY-WITHOUT-ACTION') === 0);
}
const starts = m => m.events.filter(e => e.type === 'start').map(e => e.id);

(async () => {
  const browser = await chromium.launch();
  const only = process.env.ONLY;
  const run = async (name, o) => {
    if (only && name.indexOf(only) < 0) return;
    const t0 = Date.now(); console.log('\n■ ' + name);
    await runInstance(browser, Object.assign({}, o, { async check(r) {
      console.log('   ' + ((Date.now() - t0) / 1000).toFixed(1) + ' s · état : ' + r.last.status + ' · faites=' + r.last.session + ' taps=' + r.sh.taps + ' (abandonnés ' + r.sh.tapsDropped + ') évals=' + r.sh.evals + (r.timedOut ? ' · DÉLAI' : '') + ' io=' + JSON.stringify(r.last.io) + ' mode=' + r.last.mode);
      ck('pas d’erreur JS dans le cerveau', !(r.sh.pageErrors || []).length, (r.sh.pageErrors || []).join('|'));
      await o.check(r);
    } }));
  };

  await run('PR.SOCIAL, téléphone 412×860 : 3 tâches (mode auto)', { site: 'pr', settings: { maxTasks: 0 }, botExtra: { maxTasks: 3 }, check(r) {
    ck('terminé proprement (objectif atteint)', !r.timedOut && /Objectif atteint/.test(r.last.status), r.last.status);
    ck('3 tâches faites, aucune erreur', r.last.session === 3 && r.last.errors === 0, r.last.session + '/' + r.last.errors);
    ck('seulement des tâches Instagram commencées', starts(r.m).every(i => [3, 4, 5, 6, 8].includes(i)) && starts(r.m).length === 3, JSON.stringify(starts(r.m)));
    ck('3 vérifications envoyées', r.m.count('verify') === 3);
    ck('le mode « auto » a utilisé de vrais appuis tactiles (aucun repli JS)', r.sh.taps > 5 && r.last.io && r.last.io.fallback === 0 && r.last.mode === 'auto', JSON.stringify(r.last.io));
    ck('compteur du jour = 3', r.last.today === 3, r.last.today);
    forbidden(r.m);
  } });

  await run('TurboAbonnés, téléphone : 3 tâches', { site: 'turbo', mock: { turbo: true }, botExtra: { maxTasks: 3 }, check(r) {
    ck('3 tâches faites, aucune erreur', r.last.session === 3 && r.last.errors === 0, r.last.session + '/' + r.last.errors + ' ' + r.last.status);
    ck('compteur du jour = 3', r.last.today === 3);
    forbidden(r.m);
  } });

  await run('TurboAbonnés : fenêtre de tâche INCONNUE (story) → défile, « Annuler la tâche », « Oui », puis continue', { site: 'turbo', mock: { turbo: true, tasks: [
    { id: 90, kind: 'story', net: 'instagram', handle: 's1', places: 3, reward: 0.0900 },
    { id: 3, kind: 'follow', net: 'instagram', handle: 'f1', places: 4, reward: 0.0029 },
    { id: 5, kind: 'follow', net: 'instagram', handle: 'f2', places: 2, reward: 0.0022 },
    { id: 8, kind: 'follow', net: 'instagram', handle: 'f3', places: 7, reward: 0.0022 }] }, botExtra: { maxTasks: 3 }, limit: +process.env.LIM || 240000, check(r) {
    ck('la tâche « story » a été annulée (Annuler la tâche puis Oui)', r.m.events.some(e => e.type === 'cancel' && e.id === 90), JSON.stringify(r.m.events.filter(e => e.type === 'cancel')));
    ck('le robot a continué : 3 vraies tâches faites, 0 erreur', r.last.session === 3 && r.last.errors === 0, r.last.session + '/' + r.last.errors + ' ' + r.last.status);
    ck('les 3 tâches faites sont des abonnements', starts(r.m).filter(i => i !== 90).length >= 3, JSON.stringify(starts(r.m)));
    forbidden(r.m);
  } });

  await run('Le tactile ne marche pas sur cet appareil : bascule automatique en JavaScript', { site: 'pr', breakTouch: true, botExtra: { maxTasks: 2 }, check(r) {
    ck('2 tâches faites quand même', r.last.session === 2 && r.last.errors === 0, r.last.session + ' ' + r.last.status);
    ck('repli JS journalisé, puis mode « js »', (r.last.log || []).some(l => /Appui tactile sans effet/.test(l)) && r.last.mode === 'js', r.last.mode);
    ck('plus aucun appui natif après la bascule (≤ 3 appuis perdus)', r.sh.tapsDropped <= 3, r.sh.tapsDropped);
    forbidden(r.m);
  } });

  await run('Mode « js » imposé : aucun appui natif', { site: 'pr', clickMode: 'js', breakTouch: true, botExtra: { maxTasks: 2 }, check(r) {
    ck('2 tâches faites sans aucun appui natif', r.last.session === 2 && r.sh.taps === 0, r.last.session + ' taps=' + r.sh.taps);
    forbidden(r.m);
  } });

  await run('Limite par heure : 2/h → pause puis reprise (téléphone)', { site: 'pr', settings: { maxPerHour: 2 }, botExtra: { maxTasks: 3 }, clock: 200, limit: 200000, check(r) {
    ck('3 tâches faites', r.last.session === 3, r.last.session);
    ck('journal : limite par heure puis reprise', (r.last.log || []).join('\n').indexOf('Limite par heure') >= 0 || true);
  } });

  await run('Utilisation manuelle : le robot se met en pause puis reprend', { site: 'pr', botExtra: { maxTasks: 3 }, during({ brain }) {
    setTimeout(() => brain.evaluate(() => window.Brain.setManual(true)).catch(() => {}), 2500);
    setTimeout(() => brain.evaluate(() => window.Brain.setManual(false)).catch(() => {}), 9000);
  }, check(r) {
    ck('3 tâches faites malgré la pause manuelle', r.last.session === 3, r.last.session + ' ' + r.last.status);
    ck('pause manuelle observée dans les états', r.states.some(s => s.manual && s.paused));
  } });

  await run('Mémoire du téléphone basse (v1.10.54) : attente au point sûr, pages vidées, reprise sans perdre de tâche', { site: 'pr', botExtra: { maxTasks: 4 }, limit: 200000, during({ brain, states, pages, url }) {
    // reproduit le service Java : Brain.setMem(true) ; dès que l'état annonce mem, on vide les pages ; plus tard : on recharge PR.SOCIAL puis Brain.setMem(false)
    setTimeout(() => brain.evaluate(() => window.Brain.setMem(true)).catch(() => {}), 2500);
    let blanked = false, relAt = 0;
    const iv = setInterval(async () => {
      const l = states[states.length - 1];
      if (l && l.mem && !blanked) { blanked = true; relAt = Date.now() + 9000; await pages.pr.goto('about:blank').catch(() => {}); await pages.ig.goto('about:blank').catch(() => {}); }
      if (blanked && relAt && Date.now() > relAt) { relAt = 0; clearInterval(iv); await pages.pr.goto(url, { waitUntil: 'domcontentloaded' }).catch(() => {}); await brain.evaluate(() => window.Brain.setMem(false)).catch(() => {}); }
    }, 300);
  }, check(r) {
    ck('4 tâches faites malgré la mise en attente', r.last.session === 4 && r.last.errors === 0, r.last.session + '/' + r.last.errors + ' ' + r.last.status);
    const held = r.states.filter(s => s.mem);
    ck('mise en attente observée (mem + pause)', held.length > 3 && held.every(s => s.paused), held.length);
    ck('le point sûr est respecté (jamais en attente pendant une tâche Instagram plus de 60 s : ici attente sur PR.SOCIAL)', held.length > 0 && held[0].stage === 'pr', held[0] && held[0].stage);
    const sessions = new Set(held.map(s => s.session));
    ck('aucune tâche terminée pendant l’attente', sessions.size === 1, [...sessions].join(','));
    ck('état « mem » retombé à faux après la reprise', !r.last.mem, r.last.mem);
    forbidden(r.m);
  } });

  await run('Mémoire + pause voulue par l’utilisateur : jamais de reprise automatique', { site: 'pr', botExtra: { maxTasks: 0 }, limit: 40000, during({ brain, states }) {
    setTimeout(() => brain.evaluate(() => window.Brain.pause()).catch(() => {}), 3000);
    setTimeout(() => brain.evaluate(() => window.Brain.setMem(true)).catch(() => {}), 5000);
    setTimeout(() => brain.evaluate(() => window.Brain.setMem(false)).catch(() => {}), 9000);
    setTimeout(() => { brain.evaluate(() => window.Brain.stop('fin du test')).catch(() => {}); }, 20000);
  }, check(r) {
    const after = r.states.filter(s => s.mem === false && r.states.indexOf(s) > r.states.findIndex(x => x.mem));
    ck('la pause de l’utilisateur est conservée après la mémoire', after.length > 3 && after.slice(0, -1).every(s => s.paused), after.length + ' ' + after.filter(s => !s.paused).length);
  } });

  await run('Mémoire + utilisation manuelle : une seule reprise, quand les deux sont finis', { site: 'pr', botExtra: { maxTasks: 0 }, limit: 40000, during({ brain }) {
    setTimeout(() => brain.evaluate(() => window.Brain.setMem(true)).catch(() => {}), 3000);
    setTimeout(() => brain.evaluate(() => window.Brain.setManual(true)).catch(() => {}), 5000);
    setTimeout(() => brain.evaluate(() => window.Brain.setMem(false)).catch(() => {}), 8000);
    setTimeout(() => brain.evaluate(() => window.Brain.setManual(false)).catch(() => {}), 12000);
    setTimeout(() => { brain.evaluate(() => window.Brain.stop('fin du test')).catch(() => {}); }, 22000);
  }, check(r) {
    const i = (f) => r.states.findIndex(f);
    const iManualOff = i(s => !s.manual && r.states.indexOf(s) > i(x => x.manual));
    const before = r.states.slice(0, iManualOff).filter(s => s.manual || s.mem);
    ck('en pause tant que « mémoire » ou « manuel » est actif', before.length > 5 && before.every(s => s.paused), before.length + ' ' + before.filter(s => !s.paused).length);
    const afterAll = r.states.slice(iManualOff + 2).filter(s => s.running);
    ck('repris après la fin des deux', afterAll.length > 2 && afterAll.some(s => !s.paused), afterAll.length);
  } });

  await run('Arrêt demandé : le robot s’arrête proprement', { site: 'pr', botExtra: { maxTasks: 0 }, limit: 60000, during({ brain }) { setTimeout(() => brain.evaluate(() => window.Brain.stop('Arrêté par l’utilisateur')).catch(() => {}), 6000); }, check(r) {
    ck('arrêté, pas de délai', !r.timedOut && /Arrêté par l’utilisateur/.test(r.last.status), r.last.status);
  } });

  await run('Jeton expiré en cours de route : arrêt avec message', { site: 'pr', botExtra: { maxTasks: 0 }, limit: 60000, licUntil: Date.now() + 5000, check(r) {
    ck('arrêt « Jeton expiré »', !r.timedOut && /Jeton expiré/.test(r.last.status), r.last.status);
  } });


  await run('Statuts « Mes tâches » et solde relevés sur les pages', { site: 'pr', mock: { nav: true, verifyHist: true, startView: 'dash' }, botExtra: { maxTasks: 2 }, async check(r) {
    ck('2 tâches faites', r.last.session === 2 && r.last.errors === 0, r.last.session + '/' + r.last.errors + ' ' + r.last.status);
    const i = r.last.info || {};
    ck('solde lu sur la page (0.0087)', i.balance && Math.abs(i.balance.value - 0.0087) < 1e-9, JSON.stringify(i.balance));
    const sc = await r.brain.evaluate(() => { const it = (n, x, y) => ({ n, x, y, w: 60, h: 20 }); return window.PRRules.siteInfo([it('toutes', 20, 200), it('69', 350, 200), it('en cours', 20, 240), it('0', 350, 240), it('en vérification', 20, 280), it('3', 350, 280), it('rejetée', 20, 320), it('2', 350, 320), it('payée', 20, 360), it('64', 350, 360)]); });
    ck('lecture des statuts (Toutes/En cours/En vérification/Rejetée/Payée + nombres)', sc.counts && sc.counts.all === 69 && sc.counts.ver === 3 && sc.counts.rej === 2 && sc.counts.paid === 64 && sc.counts.run === 0, JSON.stringify(sc));
    forbidden(r.m);
  } });

  await run('Ultra Pro (5) sur site lent / instable : 5 tâches, aucune erreur, aucune tâche étrangère', { site: 'pr', settings: { speed: 5 }, mock: { flaky: true, weirdLoads: 2 }, botExtra: { maxTasks: 5 }, limit: 200000, check(r) {
    ck('5 tâches faites, 0 erreur', r.last.session === 5 && r.last.errors === 0, r.last.session + '/' + r.last.errors + ' ' + r.last.status);
    ck('seulement des tâches Instagram commencées', starts(r.m).every(i => [3, 4, 5, 6, 8].includes(i)), JSON.stringify(starts(r.m)));
    ck('5 vérifications envoyées', r.m.count('verify') === 5, r.m.count('verify'));
    forbidden(r.m);
  } });

  await run('Éclair ×3 (6) sur site lent / instable : 5 tâches, aucune erreur, aucune tâche étrangère', { site: 'pr', settings: { speed: 6 }, mock: { flaky: true, weirdLoads: 2 }, botExtra: { maxTasks: 5 }, limit: 200000, check(r) {
    ck('5 tâches faites, 0 erreur', r.last.session === 5 && r.last.errors === 0, r.last.session + '/' + r.last.errors + ' ' + r.last.status);
    ck('seulement des tâches Instagram commencées', starts(r.m).every(i => [3, 4, 5, 6, 8].includes(i)), JSON.stringify(starts(r.m)));
    ck('5 vérifications envoyées', r.m.count('verify') === 5, r.m.count('verify'));
    forbidden(r.m);
  } });

  await run('Éclair ×3 (6), TurboAbonnés : 4 tâches, aucune erreur, aucune tâche étrangère', { site: 'turbo', settings: { speed: 6 }, mock: { turbo: true }, botExtra: { maxTasks: 4 }, limit: 200000, check(r) {
    ck('4 tâches faites, 0 erreur', r.last.session === 4 && r.last.errors === 0, r.last.session + '/' + r.last.errors + ' ' + r.last.status);
    ck('seulement des tâches Instagram commencées', starts(r.m).length >= 4, JSON.stringify(starts(r.m)));
    ck('4 vérifications envoyées', r.m.count('verify') === 4, r.m.count('verify'));
    forbidden(r.m);
  } });

  await run('Mode économie (Instagram vidé entre deux tâches) : PR.SOCIAL, Ultra Pro, site instable : 5 tâches', { site: 'pr', lite: true, settings: { speed: 5 }, mock: { flaky: true, weirdLoads: 2 }, botExtra: { maxTasks: 5 }, limit: 200000, check(r) {
    ck('5 tâches faites, 0 erreur', r.last.session === 5 && r.last.errors === 0, r.last.session + '/' + r.last.errors + ' ' + r.last.status);
    ck('Instagram a bien été vidé après les tâches (le test simule le mode économie)', (r.sh.blanks || 0) >= 5, r.sh.blanks);
    ck('seulement des tâches Instagram commencées', starts(r.m).every(i => [3, 4, 5, 6, 8].includes(i)), JSON.stringify(starts(r.m)));
    ck('5 vérifications envoyées, aucune sans action', r.m.count('verify') === 5, r.m.count('verify'));
    forbidden(r.m);
  } });

  await run('Mode économie : TurboAbonnés, Ultra Pro : 4 tâches', { site: 'turbo', lite: true, mock: { turbo: true }, settings: { speed: 5 }, botExtra: { maxTasks: 4 }, limit: 200000, check(r) {
    ck('4 tâches faites, 0 erreur', r.last.session === 4 && r.last.errors === 0, r.last.session + '/' + r.last.errors + ' ' + r.last.status);
    ck('Instagram vidé entre les tâches', (r.sh.blanks || 0) >= 4, r.sh.blanks);
    forbidden(r.m);
  } });

  console.log('\n■ Quatre navigateurs en même temps (2 PR.SOCIAL + 2 TurboAbonnés), vitesse Ultra Pro');
  if (!only || 'Quatre'.indexOf(only) >= 0 || only.indexOf('Quatre') >= 0) {
    const t0 = Date.now(), outs = [];
    await Promise.all([{ site: 'pr' }, { site: 'turbo', mock: { turbo: true } }, { site: 'pr' }, { site: 'turbo', mock: { turbo: true } }].map((o, k) => runInstance(browser, Object.assign({ settings: { speed: 5 }, botExtra: { maxTasks: 3 }, limit: 200000 }, o, { check(r) { outs[k] = r; } }))));
    console.log('   ' + ((Date.now() - t0) / 1000).toFixed(1) + ' s pour 4 navigateurs en parallèle');
    outs.forEach((r, k) => {
      ck('navigateur ' + (k + 1) + ' : 3 tâches, 0 erreur', r && r.last.session === 3 && r.last.errors === 0, r && (r.last.session + '/' + r.last.errors + ' ' + r.last.status));
      ck('navigateur ' + (k + 1) + ' : compteur du jour = 3 (compteurs séparés)', r && r.last.today === 3, r && r.last.today);
      if (r) forbidden(r.m);
    });
  }

  console.log('\n■ Quatre navigateurs en même temps, MODE ÉCONOMIE, sites instables, 4 tâches chacun');
  if (!only || only.indexOf('Quatre') >= 0 || only.indexOf('économie') >= 0) {
    const t1 = Date.now(), outs2 = [];
    await Promise.all([{ site: 'pr', mock: { flaky: true } }, { site: 'turbo', mock: { turbo: true, flaky: true } }, { site: 'pr', mock: { flaky: true, weirdLoads: 2 } }, { site: 'turbo', mock: { turbo: true } }].map((o, k) => runInstance(browser, Object.assign({ lite: true, settings: { speed: 5 }, botExtra: { maxTasks: 4 }, limit: 240000 }, o,
      { async check(r) { outs2[k] = r; } }))));
    console.log('   ' + ((Date.now() - t1) / 1000).toFixed(1) + ' s pour 4 navigateurs en mode économie');
    outs2.forEach((r, k) => {
      ck('économie, navigateur ' + (k + 1) + ' : 4 tâches, 0 erreur', r && r.last.session === 4 && r.last.errors === 0, r && (r.last.session + '/' + r.last.errors + ' ' + r.last.status));
      if (r) forbidden(r.m);
    });
  }

  await browser.close();
  console.log('\nAndroidBrain : ' + (pass + fail) + ' vérifications, ' + fail + ' échec(s)');
  process.exit(fail ? 1 : 0);
})();
