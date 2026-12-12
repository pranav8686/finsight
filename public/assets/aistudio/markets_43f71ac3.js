(function () {
  "use strict";
  var params = new URLSearchParams(location.search);

  function show(panelId) {
    document.querySelectorAll(".toggle-btn").forEach(function (b) { b.classList.toggle("active", b.dataset.panel === panelId); });
    document.querySelectorAll(".market-panel").forEach(function (p) { p.classList.toggle("active", p.id === panelId); });
  }
  document.querySelectorAll(".toggle-btn").forEach(function (b) {
    b.addEventListener("click", function () { show(b.dataset.panel); });
  });

  function searchStocks(q) {
    var tbody = document.getElementById("stock-results"), hint = document.getElementById("stock-count-hint");
    fetch("/api/nse-stocks?q=" + encodeURIComponent(q)).then(function (r) { return r.json(); }).then(function (d) {
      var note = d.source === "builtin" ? " · NSE's site was unreachable, so a built-in list of popular stocks is shown" : "";
      hint.textContent = d.total_available.toLocaleString("en-IN") + " stocks available — showing " + d.results.length + " matches" + note;
      if (!d.results.length) { tbody.innerHTML = '<tr><td colspan="4" class="empty-state">No matches found.</td></tr>'; return; }
      tbody.innerHTML = d.results.map(function (s) {
        return '<tr><td class="mono symbol"><a href="/stock/' + encodeURIComponent(s.symbol) + '">' + FS.esc(s.symbol) +
          "</a></td><td>" + FS.esc(s.name) + '</td><td class="mono price-cell">—</td><td><button type="button" class="btn-secondary small quote-btn" data-symbol="' +
          FS.esc(s.symbol) + '">Get live price</button></td></tr>';
      }).join("");
      document.querySelectorAll(".quote-btn").forEach(function (btn) {
        btn.addEventListener("click", function () {
          var cell = btn.closest("tr").querySelector(".price-cell");
          btn.disabled = true; btn.textContent = "Fetching…";
          fetch("/api/quote/" + encodeURIComponent(btn.dataset.symbol)).then(function (r) { return r.json(); }).then(function (q) {
            cell.innerHTML = q.price != null ? FS.inr(q.price) + ' <span class="quote-time">@ ' + q.fetched_at + "</span>" : "Unavailable";
            btn.textContent = q.price != null ? "Refresh" : "Retry"; btn.disabled = false;
          }).catch(function () { cell.textContent = "Error"; btn.textContent = "Retry"; btn.disabled = false; });
        });
      });
    }).catch(function () { tbody.innerHTML = '<tr><td colspan="4" class="empty-state">Could not load the stock list right now.</td></tr>'; });
  }

  function searchFunds(q) {
    var tbody = document.getElementById("mf-results"), hint = document.getElementById("mf-count-hint");
    fetch("/api/mf-schemes?q=" + encodeURIComponent(q)).then(function (r) { return r.json(); }).then(function (d) {
      var note = d.source === "mfapi" ? " · NAVs load on each fund's page" : "";
      hint.textContent = d.total_available.toLocaleString("en-IN") + " schemes available — showing " + d.results.length + " matches" + note;
      if (!d.results.length) { tbody.innerHTML = '<tr><td colspan="3" class="empty-state">' +
        (d.total_available ? "No matches found." : "Could not load the mutual fund list right now.") + "</td></tr>"; return; }
      tbody.innerHTML = d.results.map(function (f) {
        return '<tr><td><a href="/fund/' + encodeURIComponent(f.scheme_code) + '">' + FS.esc(f.scheme_name) + '</a></td><td class="mono">' +
          (f.nav ? "₹" + FS.esc(f.nav) : "—") + '</td><td class="mono">' + FS.esc(f.date || "—") + "</td></tr>";
      }).join("");
    }).catch(function () { tbody.innerHTML = '<tr><td colspan="3" class="empty-state">Could not load the mutual fund list right now.</td></tr>'; });
  }

  var stockInput = document.getElementById("stock-search"), mfInput = document.getElementById("mf-search");
  stockInput.addEventListener("input", FS.debounce(function (e) { searchStocks(e.target.value); }, 300));
  mfInput.addEventListener("input", FS.debounce(function (e) { searchFunds(e.target.value); }, 300));

  var q = params.get("q") || "";
  if (params.get("tab") === "funds") { show("mf-panel"); mfInput.value = q; }
  else { stockInput.value = q; }
  searchStocks(stockInput.value);
  searchFunds(mfInput.value);
})();
