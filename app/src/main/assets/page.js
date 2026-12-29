// Added to every page from the box. Pages such as the PDF tools make files in the page itself (blob: addresses),
// which Android's web view can't save, so this keeps them until the app has asked for them. FileSaver.java reads it.
(function () {
  "use strict";
  if (window.__fayaSpotFiles) { return; }

  var PART = 384 * 1024; // a multiple of 3, so the parts' base64 has no padding in the middle
  var blobs = {}, names = {}, held = null;
  var create = URL.createObjectURL, revoke = URL.revokeObjectURL, click = HTMLAnchorElement.prototype.click;

  URL.createObjectURL = function (thing) {
    var address = create.call(URL, thing);
    if (thing instanceof Blob) { blobs[address] = thing; }
    return address;
  };
  // Pages let go of a file right after the click that saves it, before the app hears of it.
  URL.revokeObjectURL = function (address) {
    revoke.call(URL, address);
    setTimeout(function () { delete blobs[address]; delete names[address]; }, 10000);
  };

  function note(link) {
    if (link && link.download && /^(blob|data):/.test(link.href)) { names[link.href] = link.download; }
  }
  HTMLAnchorElement.prototype.click = function () { note(this); return click.call(this); };
  document.addEventListener("click", function (event) {
    var link = event.target && event.target.closest ? event.target.closest("a[download]") : null;
    note(link);
  }, true);

  function read(address) {
    if (blobs[address]) { return Promise.resolve(blobs[address]); }
    return fetch(address).then(function (answer) { return answer.blob(); });
  }

  window.__fayaSpotFiles = {
    // Keeps a file for send(), and gives its name when the page chose one.
    hold: function (address) {
      held = read(address);
      held.catch(function () { /* send() says so */ });
      return names[address] || "";
    },

    // Waits for the app's message, which brings a port, then sends the file in parts, each when the app asks for it.
    send: function (token) {
      var file = held;
      held = null;
      window.addEventListener("message", function ready(event) {
        if (event.data !== token || !event.ports.length) { return; }
        window.removeEventListener("message", ready, true);
        event.stopImmediatePropagation();
        var port = event.ports[0];
        function failed() { port.postMessage("failed"); }
        if (!file) { failed(); return; }
        file.then(function (blob) {
          var at = 0;
          port.onmessage = function () {
            if (at >= blob.size) { port.postMessage("end"); return; }
            var reader = new FileReader();
            reader.onload = function () { port.postMessage("part:" + reader.result.slice(reader.result.indexOf(",") + 1)); };
            reader.onerror = failed;
            reader.readAsDataURL(blob.slice(at, at + PART));
            at += PART;
          };
          port.postMessage("size:" + blob.size);
        }, failed);
      }, true);
    }
  };
})();
