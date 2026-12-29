/* TurboPR Android — « cerveau » d'un navigateur intégré : fait tourner le VRAI core/bot.js (celui de TurboPR PC) dans un WebView invisible.
 * Java appelle Brain.* ; le cerveau rappelle Native.event(json) (état, journal, compteurs). */
(function (root) {
  'use strict';
  var Pf = root.PRPrefs, B = root.PRBot, CA = root.ChromeAdapter, AIO = root.AndroidIO;
  var siteSaved = null, cfg = null, bot = null, io = null, adapter = null, stats = null, running = false, manual = false, wasRunning = false, lastEmit = 0, timer = null, lc = { c: 0, s: 0 }, tail = [];
  function ev(o) { try { root.Native.event(JSON.stringify(o)); } catch (e) { /* ignore */ } }
  function note(msg) { var d = new Date(), p = function (n) { return (n < 10 ? '0' : '') + n; }; tail.push(p(d.getHours()) + ':' + p(d.getMinutes()) + ':' + p(d.getSeconds()) + '  ' + msg); if (tail.length > 60) tail.shift(); }
  function snapshot() {
    var st = bot ? bot.state() : null, p = Pf.normalize((cfg && cfg.settings) || {}), n = stats ? stats.doneToday() : 0;
    return { t: 'state', id: cfg ? cfg.id : 0, running: !!(st && st.running), paused: !!(st && st.paused), manual: manual, status: st ? st.status : 'Prêt', phase: st ? st.phase : 0, stage: st ? st.stage : 'pr',
      site: p.site, session: st ? st.sessionDone : 0, today: n, hour: root.PRRules.hourCount(stats ? stats.hourStamps() : [], Date.now()), maxHour: p.maxPerHour, maxDay: p.maxPerDay,
      cancelled: st ? st.stats.cancelled : 0, skipped: st ? st.stats.skipped : 0, errors: st ? st.stats.errors : 0, cool: st ? st.cool : 0, cf: st ? st.cf : '',
      info: (st && st.site) || siteSaved, log: (st ? st.journal.slice(-25) : []).concat(tail.slice(-8)).slice(-30), io: io ? io.stats : null, mode: io ? io.mode : '' };
  }
  function emit(force) {
    var now = Date.now();
    if (!force && now - lastEmit < 700) return;
    lastEmit = now; ev(snapshot());
  }
  function onUpdate(st) {
    if (!stats) return;
    if (st.stats.cancelled > lc.c) stats.add(Pf.ST.CANCEL, st.stats.cancelled - lc.c);
    if (st.stats.skipped > lc.s) stats.add(Pf.ST.SKIP, st.stats.skipped - lc.s);
    lc = { c: st.stats.cancelled, s: st.stats.skipped };
    emit(false);
  }
  var Brain = {
    /** cfg : { id, settings: {…réglages PC…}, licUntil: ms (0 = pas de limite), clock: 1 (tests : > 1) } */
    init: function (c) {
      cfg = c || {};
      try { siteSaved = JSON.parse(root.localStorage.getItem('wb' + cfg.id + '-site') || 'null'); } catch (e) { siteSaved = null; }      // dernier solde / statuts connus (avant la 1re lecture)
      ev({ t: 'ready', id: cfg.id }); emit(true); return 'ok';
    },
    start: async function () {
      if (running) return 'déjà en marche';
      var p = Pf.normalize(cfg.settings || {});
      if (!p.netIg || (!p.kindFollow && !p.kindLike)) { note('Cochez au moins « Abonnement » ou « J\'aime »'); emit(true); return 'réglages'; }
      running = true; lc = { c: 0, s: 0 };
      try {
        stats = new Pf.Stats(root.localStorage, null, 'wb' + cfg.id + '-');
        io = new AIO({ clickMode: cfg.clickMode || 'auto', log: note });
        adapter = new CA(io, { cursor: false, wheel: false, scale: cfg.clock || 1, rnd: Math.random });
        var o = Pf.botOptions(p, stats.doneToday()); o.hourSeed = stats.hourStamps();
        bot = new B.Bot(adapter, Object.assign(o, { testMode: p.testMode, onUpdate: onUpdate, onSite: function (si) { try { root.localStorage.setItem('wb' + cfg.id + '-site', JSON.stringify(si)); } catch (e) { /* plein */ } emit(true); }, onTaskDone: function (t) { stats.done(t && t.kind); emit(true); } }, cfg.botExtra || {}));
        clearInterval(timer);
        timer = setInterval(function () {
          if (cfg.licUntil > 0 && Date.now() > cfg.licUntil && bot && bot.running) bot.stop('Jeton expiré : activez un nouveau jeton');
          emit(true);
        }, 2000);
        note('Navigateur ' + cfg.id + ' : démarrage (' + o.siteName + ')');
        var run = bot.run(); emit(true);
        await run;
      } catch (e) { note('Erreur : ' + (e && e.message ? e.message : e)); }
      finally { running = false; clearInterval(timer); timer = null; emit(true); ev({ t: 'ended', id: cfg.id, status: bot ? bot.status : '' }); }
      return 'terminé';
    },
    stop: function (why) { if (bot && bot.running) bot.stop(why || 'Arrêté par l’utilisateur'); emit(true); return 'ok'; },
    pause: function () { if (bot && bot.running && !bot.paused) bot.pause(); emit(true); return 'ok'; },
    resume: function () { if (bot && bot.running && bot.paused) bot.resume(); emit(true); return 'ok'; },
    /** Utilisation manuelle (fenêtre de connexion ouverte) : le robot se met en pause tout seul puis reprend. */
    setManual: function (on) {
      on = !!on; if (on === manual) return 'ok'; manual = on;
      if (on) { wasRunning = !!(bot && bot.running && !bot.paused); if (wasRunning) bot.pause(); note('Utilisation manuelle : robot en pause'); }
      else if (wasRunning && bot && bot.running) { bot.resume(); wasRunning = false; note('Utilisation manuelle terminée : reprise'); }
      emit(true); return 'ok';
    },
    update: function (settings) {
      if (!cfg) return 'non initialisé'; cfg.settings = settings || cfg.settings;
      if (bot && bot.running) { var p = Pf.normalize(cfg.settings), o = Pf.botOptions(p, stats ? stats.doneToday() : 0); delete o.dayDone; delete o.hourSeed; Object.keys(o).forEach(function (k) { if (k !== 'onUpdate' && k !== 'onTaskDone') bot.o[k] = o[k]; }); bot.o.testMode = p.testMode }
      emit(true); return 'ok';
    },
    setLicense: function (until) { if (cfg) cfg.licUntil = +until || 0; return 'ok'; },
    state: function () { return JSON.stringify(snapshot()); }
  };
  root.Brain = Brain;
})(typeof self !== 'undefined' ? self : this);
