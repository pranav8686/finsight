(function () {
  "use strict";
  fetch("/api/market-pulse").then(function (r) { return r.json(); }).then(function (data) {
    var items = data.items || [];
    var cards = document.getElementById("index-cards");
    var idx = items.filter(function (i) { return i.is_index; });
    cards.innerHTML = idx.length ? idx.map(function (i) {
      var up = i.change_pct >= 0;
      return '<div class="tile"><span class="label">' + FS.esc(i.label) + '</span><b class="mono big">' +
        i.price.toLocaleString("en-IN") + '</b><span class="mono ' + (up ? "positive" : "negative") + '">' +
        (up ? "▲" : "▼") + " " + Math.abs(i.change_pct) + "%</span></div>";
    }).join("") : '<div class="tile muted">Index data unavailable right now.</div>';

    var stocks = items.filter(function (i) { return !i.is_index; });
    function rows(list) {
      return list.length ? list.map(function (s) {
        var up = s.change_pct >= 0;
        return '<a class="mover" href="/stock/' + encodeURIComponent(s.label) + '"><b>' + FS.esc(s.label) +
          '</b><span class="mono">' + FS.inr(s.price) + '</span><span class="mono ' + (up ? "positive" : "negative") +
          '">' + (up ? "▲" : "▼") + " " + Math.abs(s.change_pct) + "%</span></a>";
      }).join("") : '<p class="muted">Data unavailable right now.</p>';
    }
    var sorted = stocks.slice().sort(function (a, b) { return b.change_pct - a.change_pct; });
    document.getElementById("gainers").innerHTML = rows(sorted.slice(0, 5));
    document.getElementById("losers").innerHTML = rows(sorted.slice(-5).reverse());
  }).catch(function () {
    document.getElementById("index-cards").innerHTML = '<div class="tile muted">Live data unavailable right now.</div>';
  });
})();
