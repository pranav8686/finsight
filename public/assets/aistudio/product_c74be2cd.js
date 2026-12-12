const themeButton = document.querySelector("#site-theme");
const root = document.documentElement;
function updateThemeButton() {
  themeButton.textContent = root.dataset.theme === "dark" ? "Light mode" : "Dark mode";
}
updateThemeButton();
themeButton.addEventListener("click", () => {
  root.dataset.theme = root.dataset.theme === "dark" ? "light" : "dark";
  try { localStorage.setItem("fs-theme", root.dataset.theme); } catch (_) {}
  updateThemeButton();
  document.dispatchEvent(new Event("finsight-theme"));
});

const ticker = document.querySelector("#quote-track");
const viewport = document.querySelector("#quote-viewport");
const pause = document.querySelector("#quote-pause");
const quoteFormat = new Intl.NumberFormat("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const quoteTime = new Intl.DateTimeFormat("en-IN", { timeZone: "Asia/Kolkata", dateStyle: "medium", timeStyle: "short" });
let marketSignature;

function node(tag, text, cssClass) {
  const child = document.createElement(tag);
  if (text != null) child.textContent = text;
  if (cssClass) child.className = cssClass;
  return child;
}

function priceText(row) {
  return row?.data ? quoteFormat.format(row.data.value) : "Unavailable";
}

function quoteLabel(row) {
  if (!row?.data) return "Provider quote unavailable";
  const date = new Date(row.data.as_of);
  const asOf = Number.isNaN(date.valueOf()) ? "Quote time unavailable" : quoteTime.format(date) + " IST";
  return (row.status === "cached" ? "Cached · " : "") + (row.data.source ? row.data.source + " · " : "") + asOf;
}

function changeNode(row) {
  const change = row?.data?.change;
  if (typeof change !== "number") return null;
  return node("span", (change >= 0 ? "+" : "") + change.toFixed(2) + "%",
    change >= 0 ? "positive" : "negative");
}

function tickerGroup(rows) {
  const group = node("div", null, "quote-group");
  rows.forEach(row => {
    const tile = node("span", null, "quote-item");
    tile.title = quoteLabel(row);
    tile.append(node("span", row.name), node("strong", priceText(row)));
    const change = changeNode(row);
    if (change) tile.append(change);
    group.append(tile);
  });
  return group;
}

function showQuotes(rows) {
  const signature = JSON.stringify(rows);
  if (marketSignature === signature) return;
  marketSignature = signature;
  const group = tickerGroup(rows);
  const repeat = group.cloneNode(true);
  repeat.setAttribute("aria-hidden", "true");
  ticker.replaceChildren(group, repeat);
  ticker.classList.add("is-scrolling");
  requestAnimationFrame(() => {
    ticker.style.setProperty("--ticker-duration", Math.max(25, group.scrollWidth / 65) + "s");
  });

  const cards = document.querySelector("#market-cards");
  if (cards) {
    const indices = rows.filter(row => ["NIFTY 50", "SENSEX", "BANK NIFTY"].includes(row.name));
    cards.replaceChildren(...indices.map(row => {
      const card = node("article", null, "market-index");
      card.append(node("span", row.name), node("strong", priceText(row)));
      const change = changeNode(row);
      if (change) card.append(change);
      card.append(node("span", quoteLabel(row)));
      return card;
    }));
    document.querySelector("#market-feed-note").textContent = rows.some(row => row.data) ?
      "Latest available quotes may be delayed." :
      "Market data is unavailable. Paper prices below use the simulator.";
  }

  const lookup = new Map(rows.map(row => [row.name, row]));
  document.querySelectorAll("[data-market-quote]").forEach(cell => {
    const row = lookup.get(cell.dataset.marketQuote);
    cell.textContent = row?.data ? "₹" + priceText(row) : "—";
    cell.title = quoteLabel(row);
    cell.classList.toggle("market-quote", Boolean(row?.data));
  });
  document.querySelectorAll("[data-latest-quote]").forEach(label => {
    const row = lookup.get(label.dataset.latestQuote);
    label.textContent = row?.data ? "Market ₹" + priceText(row) + " · " + quoteLabel(row) : "Market quote unavailable";
  });
}

pause.addEventListener("click", () => {
  const stopped = pause.getAttribute("aria-pressed") === "true";
  pause.setAttribute("aria-pressed", String(!stopped));
  pause.textContent = stopped ? "Pause ticker" : "Resume ticker";
  ticker.classList.toggle("is-manual", !stopped);
  viewport.classList.toggle("is-manual", !stopped);
  if (stopped) viewport.scrollLeft = 0;
});

async function refreshQuotes() {
  try {
    const response = await fetch("/api/research/ticker", { signal: AbortSignal.timeout(12000) });
    if (!response.ok) throw new Error("Quote request failed");
    showQuotes(await response.json());
  } catch {
    if (!marketSignature) {
      showQuotes(["NIFTY 50", "SENSEX", "BANK NIFTY"].map(name => ({ name, status: "unavailable" })));
    }
  }
}
refreshQuotes();
setInterval(() => { if (!document.hidden) refreshQuotes(); }, 60000);
