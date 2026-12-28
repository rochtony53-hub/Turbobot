/* TurboPR Android — navigateur intégré : « io » du ChromeAdapter (même interface que core/embedded.js / core/cdp.js sous Windows).
 * Les commandes « DevTools » du moteur sont traduites en quelques actions natives (WebView) :
 *   Native.call(id, op, json)  →  réponse asynchrone  window.__nat(id, json)   ({ result } ou { error, fatal }).
 * Opérations natives : eval, tap, key, nav (goto / reload / back), canBack, url, show, wins, capture. */
(function (root) {
  'use strict';
  var seq = 0, pending = {};
  root.__nat = function (id, json) {
    var p = pending[id]; if (!p) return; delete pending[id]; clearTimeout(p.t);
    var r; try { r = JSON.parse(json); } catch (e) { r = { error: 'réponse illisible du navigateur' }; }
    if (r && r.error) { var er = new Error(String(r.error)); if (r.fatal) er.fatal = true; p.rej(er); } else p.res(r ? r.result : undefined);
  };
  function call(op, args, timeoutMs) {
    return new Promise(function (res, rej) {
      var id = ++seq;
      pending[id] = { res: res, rej: rej, t: setTimeout(function () { if (pending[id]) { delete pending[id]; rej(new Error('délai dépassé (' + op + ')')); } }, timeoutMs || 30000) };
      try { root.Native.call(id, op, JSON.stringify(args || {})); } catch (e) { clearTimeout(pending[id].t); delete pending[id]; var f = new Error('pont natif indisponible : ' + e.message); f.fatal = true; rej(f); }
    });
  }

  /** opts : { clickMode: 'auto' | 'touch' | 'js', log(msg), sleep(ms) } */
  function AndroidIO(opts) {
    opts = opts || {};
    this.mode = opts.clickMode === 'touch' || opts.clickMode === 'js' ? opts.clickMode : 'auto';
    this.log = opts.log || function () {};
    this.pend = {}; this.touchOk = 0; this.touchBad = 0; this.stats = { taps: 0, synth: 0, fallback: 0 };
  }
  var P = AndroidIO.prototype;
  function sleep(ms) { return new Promise(function (r) { setTimeout(r, ms); }); }

  P.evalRaw = async function (tab, expr, timeoutMs) {
    var s = await call('eval', { tab: tab, expr: expr }, timeoutMs);
    var o; try { o = JSON.parse(s); } catch (e) { throw new Error('résultat illisible : ' + String(s).slice(0, 80)); }
    if (o && o.e) throw new Error(o.e);
    return o ? o.v : undefined;
  };

  /** Appui : tactile natif (touchstart/touchend réels). Mode « auto » : on vérifie qu'un « click » est bien arrivé à la page ; sinon repli JavaScript pour CET appui. */
  P.tap = async function (tab, x, y) {
    var PS = root.PRPageScript;
    this.stats.taps++;
    if (this.mode === 'js') { this.stats.synth++; await this.evalRaw(tab, PS.source); await this.evalRaw(tab, PS.call('clickSynth', [x, y])); return; }
    if (this.mode === 'touch') { await call('tap', { tab: tab, x: x, y: y }); return; }
    var before = null;
    try { before = await this.evalRaw(tab, '(function(){if(!window.__tbl){window.__tbl=1;window.__tbc=0;document.addEventListener("click",function(){window.__tbc=(window.__tbc||0)+1;},true);}window.__tbc=0;return [performance.timeOrigin,location.href];})()'); } catch (e) { before = null }
    await call('tap', { tab: tab, x: x, y: y });
    await sleep(160);
    var after = null, nav = false;
    try { after = await this.evalRaw(tab, '[window.__tbc|0,performance.timeOrigin,location.href]'); } catch (e) { nav = true; }
    if (!before) return;                                                // état de la page illisible (chargement) : on ne peut pas juger, pas de repli
    var clicked = after && after[0] > 0;
    if (!nav && after && (after[1] !== before[0] || after[2] !== before[1])) nav = true;
    if (clicked || nav) { this.touchOk++; this.touchBad = 0; return; }
    // aucun « click » n'est arrivé : l'appui tactile n'a rien déclenché
    this.touchBad++; this.stats.fallback++;
    this.log('Appui tactile sans effet (' + this.touchBad + ') : appui JavaScript pour celui-ci');
    await this.evalRaw(tab, PS.source); await this.evalRaw(tab, PS.call('clickSynth', [x, y]));
    if (this.touchBad >= 3) { this.mode = 'js'; this.log('Le tactile ne fonctionne pas (3 appuis de suite sans effet) : mode « JavaScript » activé pour la suite'); }
  };

  P.send = async function (tab, method, p, timeoutMs) {
    p = p || {};
    switch (method) {
      case 'Runtime.evaluate': {
        var s = await call('eval', { tab: tab, expr: p.expression }, timeoutMs), o;
        try { o = JSON.parse(s); } catch (e) { throw new Error('résultat illisible'); }
        if (o && o.e) return { exceptionDetails: { text: o.e, exception: { description: o.e } } };
        return { result: { value: o ? o.v : undefined } };
      }
      case 'Input.dispatchMouseEvent':
        if (p.type === 'mousePressed') { this.pend[tab] = { x: p.x, y: p.y }; return {}; }
        if (p.type === 'mouseReleased') { var d = this.pend[tab] || { x: p.x, y: p.y }; this.pend[tab] = null; await this.tap(tab, d.x, d.y); return {}; }
        return {};                                                    // mouseMoved / mouseWheel : sans objet sur un écran tactile (le défilement passe par le script de la page)
      case 'Input.dispatchKeyEvent':
        if (p.type === 'keyDown') await call('key', { tab: tab, key: p.key });
        return {};
      case 'Page.navigate': await call('nav', { tab: tab, kind: 'goto', url: p.url }); return {};
      case 'Page.reload': await call('nav', { tab: tab, kind: 'reload' }); return {};
      case 'Page.getNavigationHistory': { var cb = await call('canBack', { tab: tab }); return { currentIndex: cb ? 1 : 0, entries: [{ id: 0 }, { id: 1 }] }; }
      case 'Page.navigateToHistoryEntry': await call('nav', { tab: tab, kind: 'back' }); return {};
      default: return {};
    }
  };
  P.activate = function (tab) { return call('show', { tab: tab }); };
  P.takeNewWindows = function () { return call('wins', {}); };
  P.setCapture = function (on) { return call('capture', { on: !!on }); };
  P.tabUrl = function (tab) { return call('url', { tab: tab }); };
  P.readClipboard = function () { return Promise.resolve(''); };     // Android 10+ : lecture du presse-papiers interdite en arrière-plan

  root.AndroidIO = AndroidIO;
})(typeof self !== 'undefined' ? self : this);
