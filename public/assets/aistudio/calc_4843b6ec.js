(function () {
  "use strict";
  var mode = "sip", split = null, growth = null;
  var $ = function (id) { return document.getElementById(id); };
  var pairs = [["amount", "amount-r"], ["rate", "rate-r"], ["years", "years-r"], ["step", "step-r"]];

  function compute() {
    var amount = parseFloat($("amount").value) || 0, rate = parseFloat($("rate").value) || 0;
    var years = parseInt($("years").value, 10) || 1, step = parseFloat($("step").value) || 0;
    var labels = [], invested = [], total = [], bal = 0, inv = 0, i = rate / 1200;

    if (mode === "lump") {
      for (var y = 0; y <= years; y++) {
        labels.push("Y" + y); invested.push(amount);
        total.push(amount * Math.pow(1 + rate / 100, y));
      }
      inv = amount; bal = total[years];
    } else {
      var monthly = amount;
      labels.push("Y0"); invested.push(0); total.push(0);
      for (var yr = 1; yr <= years; yr++) {
        for (var m = 0; m < 12; m++) { bal = (bal + monthly) * (1 + i); inv += monthly; }
        labels.push("Y" + yr); invested.push(Math.round(inv)); total.push(Math.round(bal));
        if (mode === "stepup") monthly = monthly * (1 + step / 100);
      }
    }
    return { labels: labels, invested: invested, total: total, inv: inv, bal: bal };
  }

  function render() {
    var r = compute();
    $("r-invested").textContent = FS.inr(r.inv, 0);
    $("r-returns").textContent = FS.inr(r.bal - r.inv, 0);
    $("r-total").textContent = FS.inr(r.bal, 0);
    if (split) split.destroy();
    if (growth) growth.destroy();
    var text = FS.css("--text-faint"), grid = FS.css("--border");
    split = new Chart($("splitChart"), {
      type: "doughnut",
      data: { labels: ["Invested", "Returns"], datasets: [{ data: [Math.round(r.inv), Math.round(r.bal - r.inv)],
        backgroundColor: [FS.css("--border"), FS.css("--gold")], borderColor: FS.css("--bg-panel"), borderWidth: 2 }] },
      options: { responsive: true, maintainAspectRatio: false, cutout: "65%",
        plugins: { legend: { position: "bottom", labels: { color: text } } } }
    });
    growth = new Chart($("growthChart"), {
      type: "line",
      data: { labels: r.labels, datasets: [
        { label: "Total value", data: r.total, borderColor: FS.css("--gold"), backgroundColor: FS.css("--gold-soft"), fill: true, pointRadius: 0, borderWidth: 2, tension: 0.2 },
        { label: "Invested", data: r.invested, borderColor: text, borderDash: [5, 4], pointRadius: 0, borderWidth: 1.5, tension: 0 }] },
      options: { responsive: true, maintainAspectRatio: false, interaction: { mode: "index", intersect: false },
        plugins: { legend: { position: "bottom", labels: { color: text } },
          tooltip: { callbacks: { label: function (c) { return c.dataset.label + ": " + FS.inr(c.parsed.y, 0); } } } },
        scales: { x: { ticks: { color: text, maxTicksLimit: 8 }, grid: { display: false } },
                  y: { ticks: { color: text }, grid: { color: grid } } } }
    });
  }

  pairs.forEach(function (p) {
    var num = $(p[0]), rng = $(p[1]);
    num.addEventListener("input", function () { rng.value = num.value; render(); });
    rng.addEventListener("input", function () { num.value = rng.value; render(); });
  });

  function setMode(m) {
    mode = m;
    document.querySelectorAll("#calc-tabs button").forEach(function (b) { b.classList.toggle("active", b.dataset.calc === m); });
    $("l-amount").textContent = m === "lump" ? "Total investment (₹)" : "Monthly investment (₹)";
    var rng = $("amount-r"), num = $("amount");
    rng.max = m === "lump" ? 10000000 : 200000; rng.step = m === "lump" ? 5000 : 500;
    num.step = rng.step; num.value = rng.value = m === "lump" ? 100000 : 10000;
    $("f-step").hidden = m !== "stepup";
    render();
  }
  document.querySelectorAll("#calc-tabs button").forEach(function (b) {
    b.addEventListener("click", function () { setMode(b.dataset.calc); });
  });

  var qp = new URLSearchParams(location.search).get("rate");
  if (qp && !isNaN(qp)) { $("rate").value = $("rate-r").value = Math.min(30, Math.max(1, parseFloat(qp))); }
  render();
})();
