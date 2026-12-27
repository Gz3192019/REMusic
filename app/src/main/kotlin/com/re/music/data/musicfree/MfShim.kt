package com.re.music.data.musicfree

/**
 * MusicFree WebView 沙箱注入脚本：
 * - `require("axios")`：代理到 Kotlin `MfBridge.httpFetch`，支持 params/headers/data/responseType（含 arraybuffer 转 Uint8Array）；
 * - `require("cheerio")`：基于浏览器原生 DOMParser + querySelectorAll 的常用子集；
 * - `__loadMfPlugin` / `__callMfMethod`：加载 CommonJS/ESM 插件并异步回传 Promise 结果。
 */
internal object MfShim {

    val SHIM_JS: String = """
(function () {
  if (window.__mfReady) return;
  window.__mfReady = true;

  function b64ToBytes(b64) {
    if (!b64) return new Uint8Array(0);
    var bin = atob(b64);
    var arr = new Uint8Array(bin.length);
    for (var i = 0; i < bin.length; i++) arr[i] = bin.charCodeAt(i);
    return arr;
  }

  function makeCheerio(doc) {
    function wrap(list) {
      var arr = Array.prototype.slice.call(list || []);
      var o = {
        length: arr.length,
        get: function (i) { return i === undefined ? arr.slice() : (arr[i] || null); },
        toArray: function () { return arr.slice(); },
        eq: function (i) { var v = arr[i]; return wrap(v ? [v] : []); },
        first: function () { return o.eq(0); },
        last: function () { return arr.length ? o.eq(arr.length - 1) : wrap([]); },
        each: function (fn) { arr.forEach(function (el, idx) { fn.call(el, idx, el); }); return o; },
        map: function (fn) {
          var out = [];
          arr.forEach(function (el, idx) { var v = fn.call(el, idx, el); if (v !== undefined && v !== null) out.push(v); });
          return { get: function () { return out; }, length: out.length, toArray: function () { return out.slice(); } };
        },
        text: function () { return arr.map(function (el) { return el.textContent || ''; }).join(''); },
        html: function () { return arr[0] ? arr[0].innerHTML : null; },
        attr: function (name, val) {
          if (val !== undefined) { arr.forEach(function (el) { el.setAttribute(name, String(val)); }); return o; }
          return arr[0] ? arr[0].getAttribute(name) : undefined;
        },
        val: function () { return arr[0] ? (arr[0].value !== undefined ? arr[0].value : '') : undefined; },
        parent: function () { return wrap(arr.map(function (el) { return el.parentElement; }).filter(Boolean)); },
        children: function (sel) {
          var c = [];
          arr.forEach(function (el) { c = c.concat(Array.prototype.slice.call(el.children || [])); });
          var w = wrap(c);
          return sel ? w.find(sel) : w;
        },
        find: function (sel) {
          try {
            var found = [];
            arr.forEach(function (el) { found = found.concat(Array.prototype.slice.call(el.querySelectorAll(sel))); });
            return wrap(found);
          } catch (e) { return wrap([]); }
        }
      };
      return o;
    }
    var $ = function (sel) {
      if (!sel) return wrap([]);
      if (typeof sel === 'string') { try { return wrap(doc.querySelectorAll(sel)); } catch (e) { return wrap([]); } }
      if (sel.length !== undefined && typeof sel !== 'function' && !(sel instanceof Node)) return wrap(sel);
      return wrap([sel]);
    };
    $.html = function () { return doc.documentElement ? doc.documentElement.outerHTML : ''; };
    return $;
  }

  function loadCheerio(html) {
    var doc = new DOMParser().parseFromString(String(html || ''), 'text/html');
    return makeCheerio(doc);
  }

  var axios = function (config) {
    if (typeof config === 'string') config = { url: config };
    return new Promise(function (resolve, reject) {
      var cfg = {};
      config = config || {};
      for (var k in config) cfg[k] = config[k];
      cfg.headers = config.headers || {};
      if (config.transformRequest && Array.isArray(config.transformRequest)) {
        try { cfg.data = config.transformRequest[0](config.data, cfg.headers); } catch (e) {}
      }
      var reqId = 'http_' + Date.now() + '_' + Math.floor(Math.random() * 1000000);
      window.__pendingHttp = window.__pendingHttp || {};
      window.__pendingHttp[reqId] = { resolve: resolve, reject: reject };
      try {
        MfBridge.httpFetch(reqId, JSON.stringify(cfg));
      } catch (e) {
        delete window.__pendingHttp[reqId];
        reject(new Error('HTTP bridge error: ' + e));
      }
    });
  };
  axios.get = function (url, config) { config = config || {}; config.method = 'GET'; config.url = url; return axios(config); };
  axios.delete = function (url, config) { config = config || {}; config.method = 'DELETE'; config.url = url; return axios(config); };
  axios.head = function (url, config) { config = config || {}; config.method = 'HEAD'; config.url = url; return axios(config); };
  axios.post = function (url, data, config) { config = config || {}; config.method = 'POST'; config.url = url; config.data = data; return axios(config); };
  axios.put = function (url, data, config) { config = config || {}; config.method = 'PUT'; config.url = url; config.data = data; return axios(config); };
  axios.request = axios;
  axios.defaults = { headers: {} };

  window.__onHttpResult = function (reqId, ok, payloadJson) {
    var p = window.__pendingHttp && window.__pendingHttp[reqId];
    if (!p) return;
    delete window.__pendingHttp[reqId];
    if (!ok) { p.reject(new Error(String(payloadJson))); return; }
    try {
      var r = JSON.parse(payloadJson);
      if (r.arraybufferBase64 !== undefined) {
        var u8 = b64ToBytes(r.arraybufferBase64);
        r.data = u8.buffer;
      }
      r.config = {};
      r.statusText = String(r.status || '');
      p.resolve(r);
    } catch (e) { p.reject(e); }
  };

  var cheerioMod = { load: function (html) { return loadCheerio(html); } };

  function customRequire(name) {
    if (name === 'axios') return axios;
    if (name === 'cheerio') return cheerioMod;
    throw new Error('MusicFree shim 不支持模块 require("' + name + '")');
  }

  window.__loadMfPlugin = function (sourceCode) {
    try {
      var module = { exports: {} };
      var fn = new Function('module', 'exports', 'require', 'axios', 'cheerio', sourceCode + '\n;return module.exports;');
      var exported = fn(module, module.exports, customRequire, axios, cheerioMod) || module.exports;
      window.__mfPlugin = exported || {};
      var m = window.__mfPlugin;
      var methods = [];
      for (var key in m) { if (typeof m[key] === 'function') methods.push(key); }
      return JSON.stringify({
        ok: true,
        platform: String(m.platform || m.name || 'plugin'),
        version: String(m.version || '1.0.0'),
        author: String(m.author || '未知作者'),
        description: String(m.description || ''),
        methods: methods
      });
    } catch (e) {
      return JSON.stringify({ ok: false, error: String(e && e.stack ? e.message + ' ' + e.stack : e).slice(0, 400) });
    }
  };

  window.__callMfMethod = function (callId, method, argsJson) {
    var m = window.__mfPlugin;
    var fn = m ? m[method] : null;
    if (typeof fn !== 'function') {
      MfBridge.onMethodResult(callId, false, '插件未实现方法 ' + method);
      return;
    }
    var args;
    try { args = JSON.parse(argsJson || '[]'); } catch (e) { args = []; }
    try {
      Promise.resolve(fn.apply(m, args)).then(function (res) {
        try {
          MfBridge.onMethodResult(callId, true, JSON.stringify(res === undefined ? null : res));
        } catch (err) {
          MfBridge.onMethodResult(callId, false, '结果序列化失败: ' + err);
        }
      }).catch(function (err) {
        MfBridge.onMethodResult(callId, false, String(err && err.message ? err.message : err).slice(0, 500));
      });
    } catch (e) {
      MfBridge.onMethodResult(callId, false, String(e && e.message ? e.message : e).slice(0, 500));
    }
  };
})();
"""
}
