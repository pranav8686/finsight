(function () {
  "use strict";
  var root = document.getElementById("fund-root");
  if (!root) return;
  var code = root.dataset.code, chart = null, data = null, nav = null, range = "3Y";

  function draw() {
    var msg = document.getElementById("chart-msg");
    if (chart) { chart.destroy(); chart = null; }
    var h = data && data.history && data.history[range];
    if (!h || !h.values || !h.values.length) { msg.textContent = "NAV history is unavailable right now."; return; }
    msg.textContent = "";
    var up = h.values[h.values.length - 1] >= h.values[0];
    var color = up ? FS.css("--green") : FS.css("--red");
    var ctx = document.getElementById("navChart").getContext("2d");
    var grad = ctx.createLinearGradient(0, 0, 0, 320);
    grad.addColorStop(0, color + "44"); grad.addColorStop(1, color + "00");
    chart = new Chart(ctx, {
      type: "line",
      data: { labels: h.labels, datasets: [{ data: h.values, borderColor: color, backgroundColor: grad, fill: true,
        borderWidth: 2, pointRadius: 0, pointHoverRadius: 4, tension: 0.1 }] },
      options: { responsive: true, maintainAspectRatio: false, interaction: { mode: "index", intersect: false },
        plugins: { legend: { display: false }, tooltip: { callbacks: { label: function (c) { return "NAV " + FS.inr(c.parsed.y, 4); } } } },
        scales: { x: { ticks: { maxTicksLimit: 6, color: FS.css("--text-faint") }, grid: { display: false } },
                  y: { ticks: { color: FS.css("--text-faint") }, grid: { color: FS.css("--border") } } } }
    });
  }

  function setRange(r) {
    range = r;
    document.querySelectorAll("#range-tabs button").forEach(function (b) { b.classList.toggle("active", b.dataset.range === r); });
    draw();
  }

  function updateEstimate() {
    var amt = document.getElementById("amt"), est = document.getElementById("est-units");
    if (amt && est) est.textContent = nav ? ((parseFloat(amt.value) || 0) / nav).toFixed(4) : "—";
  }

  fetch("/api/fund/" + encodeURIComponent(code)).then(function (r) { return r.json(); }).then(function (d) {
    if (d.error) { document.getElementById("chart-msg").textContent = d.error; return; }
    data = d; nav = d.nav;
    if (d.name) document.getElementById("fund-name").textContent = d.name;
    if (d.category) document.getElementById("fund-cat").textContent = d.category;
    if (d.fund_house) document.getElementById("fund-house").textContent = d.fund_house;
    document.getElementById("nav").textContent = FS.inr(d.nav, 4);
    document.getElementById("navdate").textContent = d.date ? "as of " + d.date : "";

    var labels = { "1M": "1 month", "6M": "6 months", "1Y": "1 year", "3Y": "3 years", "5Y": "5 years" };
    var html = "", cagr = null;
    Object.keys(labels).forEach(function (k) {
      var r = d.returns && d.returns[k];
      var val = r ? '<b class="mono ' + (r.value >= 0 ? "positive" : "negative") + '">' + (r.value >= 0 ? "+" : "") + r.value.toFixed(2) + "%</b>" : "<b>—</b>";
      html += '<div class="stat"><span>' + labels[k] + (r && r.kind === "annualised" ? " (p.a.)" : "") + "</span>" + val + "</div>";
      if (r && r.kind === "annualised" && cagr === null) cagr = r.value;
    });
    document.getElementById("returns").innerHTML = d.partial ? '<span class="muted">Return history unavailable right now.</span>' : html;
    var rate = cagr !== null ? Math.min(30, Math.max(1, Math.round(cagr))) : 12;
    document.getElementById("sip-link").href = "/calculators?rate=" + rate;
    setRange(range);
    updateEstimate();
  }).catch(function () { document.getElementById("chart-msg").textContent = "Fund details are unavailable right now."; });

  document.querySelectorAll("#range-tabs button").forEach(function (b) {
    b.addEventListener("click", function () { setRange(b.dataset.range); });
  });
  var amt = document.getElementById("amt");
  if (amt) amt.addEventListener("input", updateEstimate);
  document.querySelectorAll('#trade-form input[name="txn_type"]').forEach(function (r) {
    r.addEventListener("change", function () {
      if (!r.checked) return;
      var sell = r.value === "SELL";
      document.getElementById("amt-field").hidden = sell;
      document.getElementById("qty-field").hidden = !sell;
      document.getElementById("est").hidden = sell;
      var btn = document.getElementById("trade-btn");
      btn.textContent = sell ? "Redeem" : "Invest";
      btn.className = sell ? "btn-sell" : "btn-buy";
    });
  });
})();
