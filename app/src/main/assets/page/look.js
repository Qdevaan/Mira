// Says what the page shows: its address, its name, and the video one looks at. It changes nothing.
(function () {
  function short(text, most) { return (text || '').replace(/\s+/g, ' ').trim().slice(0, most); }
  function said(name) {
    var tag = document.querySelector('meta[property="' + name + '"],meta[name="' + name + '"]');
    return tag ? tag.content : '';
  }
  // Pages for phones are often wider than the screen, and a feed has many videos. One looks at the one that takes the most room
  var best = null, room = 0;
  document.querySelectorAll('video').forEach(function (video) {
    var box = video.getBoundingClientRect();
    var wide = Math.min(box.right, innerWidth) - Math.max(box.left, 0), high = Math.min(box.bottom, innerHeight) - Math.max(box.top, 0);
    var area = wide > 0 && high > 0 ? wide * high : 0;
    if (area > room || !best && video.videoWidth) { best = video; room = area; }
  });
  var found = {
    at: location.href, title: short(document.title, 300), social: short(said('og:title'), 300), about: short(said('og:description'), 300), site: short(said('og:site_name'), 60),
    others: []
  };
  if (best) {
    var source = best.currentSrc || best.src || '';
    found.source = source.indexOf('http') === 0 ? source : '';
    found.width = best.videoWidth || 0;
    found.height = best.videoHeight || 0;
    found.seconds = isFinite(best.duration) ? best.duration : 0;
  }
  var picture = best && best.poster || said('og:image') || said('twitter:image');
  try { picture = picture ? new URL(picture, location.href).href : ''; } catch (e) { picture = ''; }
  found.picture = picture.indexOf('http') === 0 ? picture : '';
  // What is written in the page, for those that load a video only once it is tapped
  function add(address) {
    try { address = new URL(address, location.href).href; } catch (e) { return; }
    if (address.indexOf('http') === 0 && found.others.indexOf(address) < 0 && found.others.length < 20) found.others.push(address);
  }
  document.querySelectorAll('video source[src],video[src]').forEach(function (one) { add(one.src); });
  ['og:video:secure_url', 'og:video:url', 'og:video', 'twitter:player:stream'].forEach(function (name) { if (said(name)) add(said(name)); });
  document.querySelectorAll('script[type="application/ld+json"]').forEach(function (one) {
    var all = one.textContent.match(/"contentUrl"\s*:\s*("(?:[^"\\]|\\.)*")/g) || [];
    all.slice(0, 5).forEach(function (pair) { try { add(JSON.parse(pair.slice(pair.indexOf(':') + 1))); } catch (e) { } });
  });
  return JSON.stringify(found);
})()
