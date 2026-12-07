package com.luna.android.ui.components

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width

internal const val DOM_SCANNER_JS = """
(function() {
  if (window !== window.top) return;
  if (window.__lunaSnifferInstalled) {
    if (window.__lunaScanNow) window.__lunaScanNow();
    return;
  }
  window.__lunaSnifferInstalled = true;

  var reserved = new Set([
    'p','reel','reels','tv','share','stories','explore','accounts',
    'direct','api','about','legal','developer','directory','nametag',
    'home','search','notifications','messages','settings','compose','i'
  ]);

  function cleanHandle(raw) {
    if (!raw) return '';
    var h = String(raw).trim().replace(/^@/, '').toLowerCase();
    if (!h || reserved.has(h) || !/^[a-z0-9._]{1,40}$/.test(h)) return '';
    return h;
  }

  function findAuthorFor(el) {
    var article = el.closest ? el.closest('article') : null;
    var root = article || document.querySelector('main') || document;
    var headerLinks = root.querySelectorAll('header a[href^="/"], a[role="link"][href^="/"]');
    for (var i = 0; i < headerLinks.length; i++) {
      var href = headerLinks[i].getAttribute('href') || '';
      var seg = href.split('/').filter(Boolean)[0] || '';
      var h = cleanHandle(seg);
      if (h) return h;
      var txt = cleanHandle(headerLinks[i].textContent);
      if (txt) return txt;
    }
    var pathSeg = (location.pathname || '').split('/').filter(Boolean)[0] || '';
    return cleanHandle(pathSeg);
  }

  function bestSrc(img) {
    var srcset = img.getAttribute('srcset') || '';
    if (srcset) {
      var bestUrl = '';
      var bestW = 0;
      var bestX = 0;
      var xUrl = '';
      srcset.split(',').forEach(function(part) {
        var tokens = part.trim().split(/\s+/);
        var candUrl = tokens[0] || '';
        if (candUrl.indexOf('http') === 0 && !isCroppedUrl(candUrl)) {
          var descriptor = /^(\d+)w$/.exec(tokens[1] || '');
          var w = descriptor ? Number(descriptor[1]) : 0;
          if (w > 0 && w >= bestW) { bestW = w; bestUrl = candUrl; }
          var density = /^(\d+(?:\.\d+)?)x$/.exec(tokens[1] || '');
          var x = density ? Number(density[1]) : 0;
          if (x > 0 && x >= bestX) { bestX = x; xUrl = candUrl; }
        }
      });
      if (bestUrl) return { url: bestUrl, width: bestW };
      if (xUrl) return { url: xUrl };
    }
    return { url: img.currentSrc || img.getAttribute('src') || '' };
  }

  function scan() {
    if (!window.LunaSniffer) return;
    var pageHandle = cleanHandle((location.pathname || '').split('/').filter(Boolean)[0] || '');
    if (pageHandle) {
      window.LunaSniffer.postAccount(pageHandle);
    }

    var results = [];
    var seen = new Set();

    var imgs = document.querySelectorAll('img');
    for (var i = 0; i < imgs.length; i++) {
      var img = imgs[i];
      var source = bestSrc(img);
      var url = source.url;
      if (!url || url.indexOf('http') !== 0 || isCroppedUrl(url) || seen.has(url)) continue;
      var isCurrent = url === img.currentSrc;
      var w = source.width || (isCurrent && img.naturalWidth) || null;
      var h = (isCurrent && img.naturalHeight) || null;
      if (w > 0 && w < 80 && h > 0 && h < 80) continue;
      seen.add(url);
      var alt = (img.getAttribute('alt') || '').trim();
      var isAvatar = /profile picture|foto profil/i.test(alt) || (w > 0 && w <= 160 && h > 0 && h <= 160);
      results.push({
        url: url,
        isVideo: false,
        isAvatar: isAvatar,
        width: w,
        height: h,
        author: findAuthorFor(img),
        caption: isAvatar ? '' : alt
      });
    }

    var videos = document.querySelectorAll('video');
    for (var j = 0; j < videos.length; j++) {
      var vid = videos[j];
      var vUrl = vid.currentSrc || vid.getAttribute('src') || '';
      if (!vUrl) {
        var srcEl = vid.querySelector('source');
        if (srcEl) vUrl = srcEl.getAttribute('src') || '';
      }
      var poster = vid.getAttribute('poster') || '';
      if (vUrl && vUrl.indexOf('http') === 0 && !seen.has(vUrl)) {
        seen.add(vUrl);
        results.push({
          url: vUrl,
          poster: poster,
          isVideo: true,
          isAvatar: false,
          width: vid.videoWidth || 0,
          height: vid.videoHeight || 0,
          author: findAuthorFor(vid),
          caption: ''
        });
      }
    }

    if (results.length > 0) {
      window.LunaSniffer.postMedia(JSON.stringify(results));
    }
  }

  function isCroppedUrl(u) {
    return /(?:stp=(?:[^&]*_)?c\d|stp%3D(?:[^&%]*_)?c\d|\/c\d+\.\d+\.\d+\.\d+[a-z]?\/|[&_]c\d+\.\d+\.\d+\.\d+)/i.test(u || '');
  }

  function bestCandidate(arr) {
    if (!Array.isArray(arr) || arr.length === 0) return null;
    var hasNonCropped = false;
    for (var j = 0; j < arr.length; j++) {
      var cj = arr[j];
      var uj = cj && (cj.url || cj.src);
      if (uj && typeof uj === 'string' && uj.indexOf('http') === 0 && !isCroppedUrl(uj)) {
        hasNonCropped = true;
        break;
      }
    }
    var best = null;
    var bestW = -1;
    var bestH = -1;
    for (var i = 0; i < arr.length; i++) {
      var c = arr[i];
      var u = c && (c.url || c.src);
      if (!u || typeof u !== 'string' || u.indexOf('http') !== 0) continue;
      if (hasNonCropped && isCroppedUrl(u)) continue;
      var m = /_[ps](\d+)x(\d+)/.exec(u);
      var width = (c.width || c.config_width || 0) || (m ? parseInt(m[1], 10) : 0);
      var h = (c.height || c.config_height || 0) || (m ? parseInt(m[2], 10) : 0);
      // No size info means the un-resized original, so it outranks sized variants.
      var w = width || (!m ? Number.MAX_SAFE_INTEGER : 0);
      if (w > bestW || (w === bestW && h > bestH)) {
        bestW = w;
        bestH = h;
        best = { url: u, width: width, height: h };
      }
    }
    return best;
  }

  function extractFromApiObj(obj, out) {
    if (!obj || typeof obj !== 'object') return;
    if (Array.isArray(obj)) {
      for (var i = 0; i < obj.length; i++) extractFromApiObj(obj[i], out);
      return;
    }
    if (Array.isArray(obj.carousel_media) && obj.carousel_media.length > 0) {
      extractFromApiObj(obj.carousel_media, out);
      return;
    }
    if (obj.edge_sidecar_to_children && Array.isArray(obj.edge_sidecar_to_children.edges) && obj.edge_sidecar_to_children.edges.length > 0) {
      extractFromApiObj(obj.edge_sidecar_to_children.edges, out);
      return;
    }
    var user = (obj.user && obj.user.username) || (obj.owner && obj.owner.username) || '';
    var cap = (obj.caption && obj.caption.text) || '';
    var bestVid = bestCandidate(obj.video_versions);
    var bestImg = bestCandidate(obj.image_versions2 && obj.image_versions2.candidates) || bestCandidate(obj.display_resources);
    if (bestVid) {
      out.push({
        url: bestVid.url,
        poster: (bestImg && bestImg.url) || obj.display_url || '',
        isVideo: true,
        isAvatar: false,
        fromApi: true,
        width: bestVid.width,
        height: bestVid.height,
        author: user,
        caption: cap
      });
      return;
    } else if (typeof obj.video_url === 'string' && obj.video_url.indexOf('http') === 0) {
      out.push({
        url: obj.video_url,
        poster: (bestImg && bestImg.url) || obj.display_url || '',
        isVideo: true,
        isAvatar: false,
        fromApi: true,
        width: 0,
        height: 0,
        author: user,
        caption: cap
      });
      return;
    } else if (bestImg) {
      out.push({
        url: bestImg.url,
        isVideo: false,
        isAvatar: false,
        fromApi: true,
        width: bestImg.width,
        height: bestImg.height,
        author: user,
        caption: cap
      });
      return;
    } else if (typeof obj.display_url === 'string' && obj.display_url.indexOf('http') === 0) {
      out.push({
        url: obj.display_url,
        isVideo: false,
        isAvatar: false,
        fromApi: true,
        width: (obj.dimensions && obj.dimensions.width) || 0,
        height: (obj.dimensions && obj.dimensions.height) || 0,
        author: user,
        caption: cap
      });
      return;
    }
    var keys = Object.keys(obj);
    for (var k = 0; k < keys.length; k++) {
      var val = obj[keys[k]];
      if (val && typeof val === 'object') extractFromApiObj(val, out);
    }
  }

  function sniffJsonText(txt) {
    if (!txt || txt.length < 40 || !window.LunaSniffer) return;
    if (txt.indexOf('video_versions') === -1 &&
        txt.indexOf('video_url') === -1 &&
        txt.indexOf('image_versions2') === -1 &&
        txt.indexOf('display_url') === -1) return;
    try {
      var data = JSON.parse(txt);
      var found = [];
      extractFromApiObj(data, found);
      if (found.length > 0) window.LunaSniffer.postMedia(JSON.stringify(found.slice(0, 20)));
    } catch (e) {}
  }

  if (window.fetch) {
    var origFetch = window.fetch;
    window.fetch = function() {
      return origFetch.apply(this, arguments).then(function(resp) {
        try {
          var u = (resp && resp.url) || '';
          if (u.indexOf('/graphql') !== -1 || u.indexOf('/api/graphql') !== -1 || u.indexOf('/api/v1/') !== -1) {
            resp.clone().text().then(sniffJsonText).catch(function(){});
          }
        } catch (e) {}
        return resp;
      });
    };
  }

  if (window.XMLHttpRequest) {
    var origOpen = XMLHttpRequest.prototype.open;
    var origSend = XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.open = function(method, url) {
      this.__lunaUrl = url || '';
      return origOpen.apply(this, arguments);
    };
    XMLHttpRequest.prototype.send = function() {
      this.addEventListener('load', function() {
        try {
          var u = this.__lunaUrl || '';
          if ((u.indexOf('/graphql') !== -1 || u.indexOf('/api/graphql') !== -1 || u.indexOf('/api/v1/') !== -1) && typeof this.responseText === 'string') {
            sniffJsonText(this.responseText);
          }
        } catch (e) {}
      });
      return origSend.apply(this, arguments);
    };
  }

  window.__lunaScanNow = scan;
  var timer = null;
  function scheduleScan() {
    if (timer) clearTimeout(timer);
    timer = setTimeout(scan, 450);
  }
  window.addEventListener('scroll', scheduleScan, { passive: true });
  var observer = new MutationObserver(scheduleScan);
  if (document.body) {
    observer.observe(document.body, { childList: true, subtree: true });
  }
  setTimeout(scan, 600);
})();
"""
