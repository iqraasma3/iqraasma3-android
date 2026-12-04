(function () {
  if (window.__natInstalled || !window.NativeAudio) return;
  window.__natInstalled = true;
  var N = window.NativeAudio, P = HTMLMediaElement.prototype;
  var nid = 0, owner = 0, els = {}, handlers = {};

  function S(e) {
    if (!e.__s) {
      e.__s = { id: ++nid, src: '', cur: 0, dur: NaN, paused: true, ended: false, vol: 1, muted: false,
        rate: 1, drate: 1, ready: false, err: null, lt: 0, pp: false, pt: 0, meta: false };
      els[e.__s.id] = e;
    }
    return e.__s;
  }
  function fire(e, t) { try { e.dispatchEvent(new Event(t)); } catch (_) {} }
  function abs(u) { try { return new URL(u, location.href).href; } catch (_) { return u; } }
  function sched(e) {
    var s = S(e);
    if (s.lt) clearTimeout(s.lt);
    s.lt = setTimeout(function () { doLoad(e); }, 150);
    s.ready = false; s.ended = false; s.dur = NaN; s.cur = 0;
    fire(e, 'emptied');
  }
  function doLoad(e) {
    var s = S(e);
    s.lt = 0;
    if (!s.src) { N.stop(s.id); if (!s.paused) { s.paused = true; fire(e, 'pause'); } return; }
    for (var k in els) {
      var o = els[k];
      if (o !== e && o.__s && !o.__s.paused) { o.__s.paused = true; fire(o, 'pause'); }
    }
    owner = s.id;
    var want = !s.paused || s.pp;
    s.pp = false;
    if (want) { s.paused = false; s.pt = Date.now(); }
    N.load(s.id, s.src, s.rate, s.muted ? 0 : s.vol, want);
    fire(e, 'loadstart');
  }
  function def(name, get, set) {
    try { Object.defineProperty(P, name, { configurable: true, get: get, set: set }); } catch (_) {}
  }
  function ranges(s) {
    return { length: s.ready ? 1 : 0, start: function () { return 0; }, end: function () { return s.dur || 0; } };
  }

  def('src', function () { return S(this).src; }, function (v) {
    var s = S(this); s.src = v ? abs(String(v)) : ''; sched(this);
  });
  def('currentSrc', function () { return S(this).src; });
  def('currentTime', function () { return S(this).cur; }, function (v) {
    var s = S(this), t = +v; if (isNaN(t)) return;
    s.cur = t; s.ended = false;
    if (s.id === owner) N.seek(s.id, t);
    var e = this; fire(e, 'seeking'); setTimeout(function () { fire(e, 'seeked'); fire(e, 'timeupdate'); }, 30);
  });
  def('duration', function () { return S(this).dur; });
  def('paused', function () { return S(this).paused; });
  def('ended', function () { return S(this).ended; });
  def('seeking', function () { return false; });
  def('readyState', function () { return S(this).ready ? 4 : 0; });
  def('networkState', function () { return S(this).src ? 1 : 0; });
  def('error', function () { return S(this).err; });
  def('buffered', function () { return ranges(S(this)); });
  def('seekable', function () { return ranges(S(this)); });
  def('volume', function () { return S(this).vol; }, function (v) {
    var s = S(this); s.vol = Math.max(0, Math.min(1, +v)); if (s.id === owner) N.volume(s.id, s.muted ? 0 : s.vol);
  });
  def('muted', function () { return S(this).muted; }, function (v) {
    var s = S(this); s.muted = !!v; if (s.id === owner) N.volume(s.id, s.muted ? 0 : s.vol);
  });
  def('playbackRate', function () { return S(this).rate; }, function (v) {
    var s = S(this); s.rate = +v || 1; if (s.id === owner) N.rate(s.id, s.rate);
    fire(this, 'ratechange');
  });
  def('defaultPlaybackRate', function () { return S(this).drate; }, function (v) { S(this).drate = +v || 1; });

  P.load = function () { sched(this); };
  P.play = function () {
    var s = S(this), e = this;
    if (!s.src) return Promise.reject(new DOMException('no source', 'NotSupportedError'));
    var was = s.paused;
    s.paused = false; s.pt = Date.now();
    if (s.ended && s.lt === 0) { s.ended = false; s.cur = 0; }
    if (was) { fire(e, 'play'); }
    if (s.lt) { s.pp = true; } else { owner = s.id; N.play(s.id); }
    return Promise.resolve();
  };
  P.pause = function () {
    var s = S(this);
    s.pp = false;
    if (!s.paused) { s.paused = true; s.pt = Date.now(); fire(this, 'pause'); }
    if (s.id === owner) N.pause(s.id);
  };
  P.canPlayType = P.canPlayType || function () { return 'maybe'; };

  var ra = Element.prototype.removeAttribute, sa = Element.prototype.setAttribute;
  Element.prototype.removeAttribute = function (n) {
    if (this instanceof HTMLMediaElement && String(n).toLowerCase() === 'src') { S(this).src = ''; return; }
    return ra.apply(this, arguments);
  };
  Element.prototype.setAttribute = function (n, v) {
    if (this instanceof HTMLMediaElement && String(n).toLowerCase() === 'src') { this.src = v; return; }
    return sa.apply(this, arguments);
  };

  // Native -> page state. flags: 1 playing, 2 buffering, 4 ended, 8 error, 16 prepared
  window.__natS = function (id, pos, dur, f) {
    var e = els[id]; if (!e || id !== owner) return;
    var s = e.__s;
    if (s.lt) return;
    if (f & 8) { s.err = { code: 4, message: 'native playback error' }; s.paused = true; fire(e, 'error'); fire(e, 'pause'); return; }
    if (dur > 0 && (isNaN(s.dur) || Math.abs(s.dur - dur) > 0.05)) {
      var first = isNaN(s.dur);
      s.dur = dur; fire(e, 'durationchange');
      if (first) { s.ready = true; fire(e, 'loadedmetadata'); fire(e, 'loadeddata'); fire(e, 'canplay'); }
    }
    if (s.ended && !(f & 4)) s.ended = false;
    if (!(f & 4)) s.cur = pos;
    var playing = !!(f & 1), recent = Date.now() - s.pt < 1500;
    if ((f & 4) && !s.ended) {
      s.cur = dur > 0 ? dur : pos; s.ended = true;
      if (!s.paused) { s.paused = true; fire(e, 'pause'); }
      fire(e, 'timeupdate'); fire(e, 'ended');
      return;
    }
    if (playing && s.paused && !recent) { s.paused = false; fire(e, 'play'); fire(e, 'playing'); }
    else if (!playing && !s.paused && !recent && !s.ended) { s.paused = true; fire(e, 'pause'); }
    if (f & 2) fire(e, 'waiting');
    if (!s.paused) fire(e, 'timeupdate');
  };

  // Media Session: forward metadata, remember action handlers for native next/prev.
  var ms = navigator.mediaSession;
  if (!ms) {
    ms = { metadata: null, playbackState: 'none', setActionHandler: function () {}, setPositionState: function () {} };
    try { Object.defineProperty(navigator, 'mediaSession', { value: ms, configurable: true }); } catch (_) {}
    if (typeof window.MediaMetadata === 'undefined') window.MediaMetadata = function (o) { for (var k in o) this[k] = o[k]; };
  }
  var meta = null;
  try {
    Object.defineProperty(ms, 'metadata', {
      configurable: true,
      get: function () { return meta; },
      set: function (v) { meta = v; try { N.meta((v && v.title) || '', (v && v.artist) || ''); } catch (_) {} }
    });
  } catch (_) {}
  var osa = ms.setActionHandler;
  try {
    ms.setActionHandler = function (a, f) {
      handlers[a] = f;
      try { if (osa) osa.call(ms, a, f); } catch (_) {}
    };
  } catch (_) {}
  window.__natAction = function (a) {
    var h = handlers[a];
    if (h) { try { h({ action: a }); } catch (_) {} return; }
    if (window.__qr && window.__qr.step) window.__qr.step(a === 'nexttrack' ? 1 : -1);
  };
})();
