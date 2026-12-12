const chart = document.querySelector("#replay-chart");
document.querySelector("#print-replay")?.addEventListener("click", () => window.print());

if (chart) {
  const data = JSON.parse(document.querySelector("#replay-data").textContent);
  const slider = document.querySelector("#session-step");
  const stage = document.querySelector("#current-stage");
  const play = document.querySelector("#play");
  const prices = data.flatMap(row => [row.original, row.revised]);
  const low = Math.min(...prices);
  const high = Math.max(...prices);
  const padding = Math.max((high - low) * .1, 100);
  const formatter = new Intl.NumberFormat("en-IN", { maximumFractionDigits: 0 });
  const keys = ["original", "revised"];
  let timer;

  function render() {
    const { width, height } = chart.getBoundingClientRect();
    if (!width || !height) return;
    const density = window.devicePixelRatio || 1;
    chart.width = width * density;
    chart.height = height * density;
    const ctx = chart.getContext("2d");
    ctx.scale(density, density);
    const selected = Number(slider.value);
    const point = data[selected];
    stage.value = point.label + " · Original ₹" + formatter.format(point.original / 100)
      + " · Revised ₹" + formatter.format(point.revised / 100);
    const left = width < 500 ? 73 : 86;
    const plotHeight = height - 34;
    const bottom = low - padding;
    const range = high - low + 2 * padding;
    const y = value => 8 + (1 - (value - bottom) / range) * plotHeight;
    const x = index => left + index * (width - left - 13) / (data.length - 1);
    const palette = getComputedStyle(document.documentElement);
    ctx.font = "12px system-ui";
    for (let i = 0; i < 5; i++) {
      const value = bottom + range * i / 4;
      ctx.strokeStyle = palette.getPropertyValue("--border");
      ctx.fillStyle = palette.getPropertyValue("--muted");
      ctx.fillText("₹" + formatter.format(value / 100), 2, y(value) + 4, left - 6);
      ctx.beginPath();
      ctx.moveTo(left, y(value));
      ctx.lineTo(width - 8, y(value));
      ctx.stroke();
    }
    keys.forEach((key, series) => {
      const color = palette.getPropertyValue(series ? "--mint" : "--red");
      ctx.strokeStyle = color;
      ctx.fillStyle = color;
      ctx.lineWidth = 2;
      ctx.setLineDash(series ? [] : [5, 4]);
      ctx.beginPath();
      data.slice(0, selected + 1).forEach((row, index) => {
        if (index) ctx.lineTo(x(index), y(row[key]));
        else ctx.moveTo(x(index), y(row[key]));
      });
      ctx.stroke();
      ctx.fillText(series ? "● Revised" : "● Original", left + series * 85, height - 5);
      ctx.beginPath();
      ctx.arc(x(selected), y(point[key]), 4, 0, Math.PI * 2);
      ctx.fill();
    });
  }

  function stop() {
    clearInterval(timer);
    timer = undefined;
    play.textContent = "▶ Play replay";
  }

  play.addEventListener("click", () => {
    if (timer) { stop(); return; }
    slider.value = 0;
    render();
    play.textContent = "Pause";
    timer = setInterval(() => {
      slider.value = Number(slider.value) + 1;
      render();
      if (Number(slider.value) >= data.length - 1) stop();
    }, Math.min(650, 10000 / data.length));
  });
  slider.addEventListener("input", () => { stop(); render(); });
  new ResizeObserver(render).observe(chart);
  document.addEventListener("finsight-theme", render);
  window.addEventListener("beforeprint", () => { stop(); slider.value = slider.max; render(); });
}
