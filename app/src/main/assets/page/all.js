// Lists the files that the page leads to, and the pictures, videos and sound that are on it. It changes nothing.
(function () {
  var found = [], known = {};
  function add(address, text, what) {
    try { address = new URL(address, location.href).href.split('#')[0]; } catch (e) { return; }
    if (address.indexOf('http') !== 0 || known[address] || found.length >= 800) return;
    known[address] = 1;
    found.push({ at: address, text: (text || '').replace(/\s+/g, ' ').trim().slice(0, 120), what: what || '' });
  }
  function largest(picture) {
    var best = picture.currentSrc || picture.src, most = 0;
    (picture.srcset || '').split(/,\s+/).forEach(function (one) {
      var two = one.trim().split(/\s+/), size = parseFloat(two[1]) || 0;
      if (two[0] && size > most) { most = size; best = two[0]; }
    });
    return best;
  }
  document.querySelectorAll('video[src],video source[src]').forEach(function (one) { add(one.src, document.title, 'video'); });
  document.querySelectorAll('audio[src],audio source[src]').forEach(function (one) { add(one.src, document.title, 'audio'); });
  document.querySelectorAll('a[href]').forEach(function (one) {
    add(one.href, one.getAttribute('download') || one.textContent || one.title, one.hasAttribute('download') ? 'file' : '');
  });
  // Signs and the like are pictures too, but small ones
  document.querySelectorAll('img').forEach(function (one) { if (one.naturalWidth >= 240 && one.naturalHeight >= 160) add(largest(one), one.alt, 'image'); });
  return JSON.stringify(found);
})()
