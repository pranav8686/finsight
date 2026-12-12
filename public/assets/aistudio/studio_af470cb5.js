const canvas = document.querySelector("#price-chart");
const data = JSON.parse(document.querySelector("#chart-data").textContent);
const rangeButtons = [...document.querySelectorAll("[data-days]")];
let range = 30;

function drawChart(canvas, data, range) {
  const { width, height } = canvas.getBoundingClientRect();
  if (!width || !height) return;
  const density = window.devicePixelRatio || 1;
  canvas.width = width * density;
  canvas.height = height * density;
  const ctx = canvas.getContext("2d");
  ctx.scale(density, density);
  const series = Object.entries(data).map(([ticker, points]) => {
    const visible = points.slice(-range);
    return [ticker, visible.map(point => 100 * (point / visible[0] - 1))];
  });
  const values = series.flatMap(([, points]) => points);
  const bottom = Math.min(0, ...values) - 0.5;
  const top = Math.max(0, ...values) + 0.5;
  const left = 49;
  const right = width - 10;
  const plotHeight = height - 32;
  const y = value => 8 + (top - value) * plotHeight / (top - bottom);
  const palette = getComputedStyle(document.documentElement);
  ctx.font = "11px system-ui";
  for (let index = 0; index <= 4; index++) {
    const value = top - index * (top - bottom) / 4;
    ctx.fillStyle = palette.getPropertyValue("--muted");
    ctx.fillText(value.toFixed(1) + "%", 2, y(value) + 4);
    ctx.strokeStyle = palette.getPropertyValue("--border");
    ctx.beginPath();
    ctx.moveTo(left, y(value));
    ctx.lineTo(right, y(value));
    ctx.stroke();
  }
  ctx.fillText("First session", left, height - 4);
  ctx.textAlign = "right";
  ctx.fillText("Current session", right, height - 4);
  const selected = canvas.dataset.primary;
  for (const [ticker, points] of series) {
    ctx.strokeStyle = palette.getPropertyValue(ticker === selected ? "--mint" : "--benchmark");
    ctx.lineWidth = ticker === selected ? 2.5 : 1.5;
    ctx.beginPath();
    points.forEach((value, index) => {
      const x = left + (right - left) * index / (points.length - 1);
      if (index === 0) ctx.moveTo(x, y(value));
      else ctx.lineTo(x, y(value));
    });
    ctx.stroke();
  }
}

new ResizeObserver(() => drawChart(canvas, data, range)).observe(canvas);
const portfolioChart = document.querySelector("#portfolio-chart");
const portfolioData = JSON.parse(document.querySelector("#portfolio-data").textContent);
new ResizeObserver(() => drawChart(portfolioChart, portfolioData, Infinity)).observe(portfolioChart);
rangeButtons.forEach(button => {
  button.setAttribute("aria-pressed", String(Number(button.dataset.days) === range));
  button.addEventListener("click", () => {
    range = Number(button.dataset.days);
    rangeButtons.forEach(item => item.setAttribute("aria-pressed", String(item === button)));
    drawChart(canvas, data, range);
  });
});

const quantity = document.querySelector("#quantity");
const estimate = document.querySelector("#estimate");
const currency = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" });
quantity.addEventListener("input", () => {
  estimate.value = quantity.validity.valid
    ? currency.format(Number(quantity.form.dataset.price) * quantity.valueAsNumber / 100)
    : "—";
});

const filter = document.querySelector("#filter");
const rows = [...document.querySelectorAll("#market-table tbody tr")];
const watchFilter = document.querySelector("#watch-filter");
const watchStorage = "finsight.watchlist";
let saved = [];
try {
  const entries = JSON.parse(localStorage.getItem(watchStorage) || "[]");
  if (Array.isArray(entries)) saved = entries;
} catch (_) {}
const watchlist = new Set(saved);

function filterMarket() {
  const query = filter.value.trim().toLowerCase();
  rows.forEach(row => {
    const button = row.querySelector("[data-watch]");
    const watched = watchlist.has(button.dataset.watch);
    button.textContent = watched ? "★" : "☆";
    button.setAttribute("aria-pressed", String(watched));
    row.hidden = !row.cells[0].textContent.toLowerCase().includes(query) || (watchFilter.checked && !watched);
  });
  document.querySelector("#no-results").hidden = rows.some(row => !row.hidden);
}
document.querySelectorAll("[data-watch]").forEach(button => {
  button.addEventListener("click", () => {
    const symbol = button.dataset.watch;
    if (watchlist.has(symbol)) watchlist.delete(symbol);
    else watchlist.add(symbol);
    try { localStorage.setItem(watchStorage, JSON.stringify([...watchlist])); } catch (_) {}
    filterMarket();
  });
});
filter.addEventListener("input", filterMarket);
watchFilter.addEventListener("change", filterMarket);
filterMarket();

document.addEventListener("finsight-theme", () => {
  drawChart(canvas, data, range);
  drawChart(portfolioChart, portfolioData, Infinity);
});
