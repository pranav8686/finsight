(function () {
  "use strict";
  var root = document.getElementById("stock-root");
  if (!root) return;
  var symbol = root.dataset.symbol, chart = null, price = null, range = "1y";

  function drawChart(h) {
    var msg = document.getElementById("chart-msg");
    if (chart) { chart.destroy(); chart = null; }
    if (!h.values || !h.values.length) { msg.textContent = "Price history is unavailable right now."; return; }
    msg.textContent = "";
    var up = h.values[h.values.length - 1] >= h.values[0];
    var color = up ? FS.css("--green") : FS.css("--red");
    var ctx = document.getElementById("priceChart").getContext("2d");
    var grad = ctx.createLinearGradient(0, 0, 0, 320);
    grad.addColorStop(0, color + "44"); grad.addColorStop(1, color + "00");
    chart = new Chart(ctx, {
      type: "line",
      data: { labels: h.labels, datasets: [{ data: h.values, borderColor: color, backgroundColor: grad,
        fill: true, borderWidth: 2, pointRadius: 0, pointHoverRadius: 4, tension: 0.15 }] },
      options: { responsive: true, maintainAspectRatio: false, interaction: { mode: "index", intersect: false },
        plugins: { legend: { display: false }, tooltip: { callbacks: { label: function (c) { return FS.inr(c.parsed.y); } } } },
        scales: { x: { ticks: { maxTicksLimit: 6, color: FS.css("--text-faint") }, grid: { display: false } },
                  y: { ticks: { color: FS.css("--text-faint") }, grid: { color: FS.css("--border") } } } }
    });
  }

  function loadHistory(r) {
    range = r;
    document.querySelectorAll("#range-tabs button").forEach(function (b) { b.classList.toggle("active", b.dataset.range === r); });
    fetch("/api/history/" + encodeURIComponent(symbol) + "?range=" + r)
      .then(function (x) { return x.json(); }).then(drawChart)
      .catch(function () { drawChart({}); });
  }

  function stat(label, val) { return '<div class="stat"><span>' + label + "</span><b>" + val + "</b></div>"; }

  function loadQuote() {
    fetch("/api/stock/" + encodeURIComponent(symbol) + "/quote").then(function (r) { return r.json(); }).then(function (q) {
      var px = document.getElementById("px"), chg = document.getElementById("chg");
      if (q.price == null) { px.textContent = "Unavailable"; document.getElementById("stats").innerHTML = '<span class="muted">Live quote unavailable right now.</span>'; return; }
      price = q.price; px.textContent = FS.inr(q.price);
      if (q.change != null) {
        var up = q.change >= 0;
        chg.className = "stock-chg " + (up ? "positive" : "negative");
        chg.textContent = (up ? "▲ +" : "▼ ") + q.change.toFixed(2) + " (" + (up ? "+" : "") + q.change_pct.toFixed(2) + "%)";
      }
      document.getElementById("asof").textContent = "as of " + q.fetched_at + " · may be delayed";
      document.getElementById("stats").innerHTML =
        stat("Open", FS.inr(q.open)) + stat("Previous close", FS.inr(q.prev_close)) +
        stat("Day low", FS.inr(q.day_low)) + stat("Day high", FS.inr(q.day_high)) +
        stat("52-week low", FS.inr(q.year_low)) + stat("52-week high", FS.inr(q.year_high)) +
        stat("Volume", q.volume ? q.volume.toLocaleString("en-IN") : "—") +
        stat("Market cap", q.market_cap ? "₹" + (q.market_cap / 1e7).toLocaleString("en-IN", { maximumFractionDigits: 0 }) + " Cr" : "—");
      updateEstimate();
    }).catch(function () { document.getElementById("px").textContent = "Unavailable"; });
  }

  function updateEstimate() {
    var qty = document.getElementById("qty"), est = document.getElementById("est-amt");
    if (qty && est) est.textContent = price ? FS.inr(price * (parseFloat(qty.value) || 0)) : "—";
  }

  document.querySelectorAll("#range-tabs button").forEach(function (b) {
    b.addEventListener("click", function () { loadHistory(b.dataset.range); });
  });
  var qtyEl = document.getElementById("qty");
  if (qtyEl) qtyEl.addEventListener("input", updateEstimate);
  document.querySelectorAll('#trade-form input[name="txn_type"]').forEach(function (r) {
    r.addEventListener("change", function () {
      var sell = r.value === "SELL" && r.checked;
      if (!r.checked) return;
      var btn = document.getElementById("trade-btn");
      btn.textContent = sell ? "Sell" : "Buy";
      btn.className = sell ? "btn-sell" : "btn-buy";
    });
  });

  loadHistory(range);
  loadQuote();
  setInterval(loadQuote, 30000);
})();
