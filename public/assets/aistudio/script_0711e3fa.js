/* DBMS Console: tab switching + My Portfolio charts (ticker/clock/theme live in common.js). */
(function () {
  "use strict";

  function activate(tab) {
    var btn = document.querySelector('.tab-btn[data-tab="' + tab + '"]');
    if (!btn) return;
    document.querySelectorAll(".tab-btn[data-tab]").forEach(function (b) { b.classList.remove("active"); });
    document.querySelectorAll(".tab-panel").forEach(function (p) { p.classList.remove("active"); });
    btn.classList.add("active");
    document.getElementById(tab).classList.add("active");
  }
  document.querySelectorAll(".tab-btn[data-tab]").forEach(function (btn) {
    btn.addEventListener("click", function () { activate(btn.dataset.tab); history.replaceState(null, "", "#" + btn.dataset.tab); });
  });
  if (location.hash) activate(location.hash.slice(1));

  /* ---- My Portfolio charts ---- */
  var dataEl = document.getElementById("my-portfolio-chart-data");
  if (!dataEl || typeof Chart === "undefined") return;
  var d = JSON.parse(dataEl.textContent);
  var palette = ["#00B386", "#C9A227", "#5B8DEF", "#E5626B", "#A78BFA", "#F0955E", "#2B7A78", "#8C98B4"];
  var text = FS.css("--text-dim"), grid = FS.css("--border");

  var sector = document.getElementById("sectorAllocChart");
  if (sector && d.sectorAlloc.length) {
    new Chart(sector, { type: "doughnut",
      data: { labels: d.sectorAlloc.map(function (s) { return s.label; }),
        datasets: [{ data: d.sectorAlloc.map(function (s) { return s.value; }), backgroundColor: palette,
          borderColor: FS.css("--bg-panel"), borderWidth: 2 }] },
      options: { responsive: true, maintainAspectRatio: false, cutout: "60%",
        plugins: { legend: { position: "right", labels: { color: text, boxWidth: 12, font: { size: 11 } } } } } });
  }
  var gl = document.getElementById("gainLossChart");
  if (gl && d.holdingLabels.length) {
    new Chart(gl, { type: "bar",
      data: { labels: d.holdingLabels, datasets: [{ data: d.holdingGainLoss, borderRadius: 4,
        backgroundColor: d.holdingGainLoss.map(function (v) { return v >= 0 ? FS.css("--green") : FS.css("--red"); }) }] },
      options: { responsive: true, maintainAspectRatio: false, plugins: { legend: { display: false } },
        scales: { x: { ticks: { color: text, font: { size: 10 } }, grid: { display: false } },
                  y: { ticks: { color: text, font: { size: 10 } }, grid: { color: grid } } } } });
  }
})();
