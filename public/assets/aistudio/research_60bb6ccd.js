const formatNumber = new Intl.NumberFormat("en-IN", { maximumFractionDigits: 2 });
const formatMoney = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" });
const compare = new Map();
const fundStorageKey = "finsight.research.funds";

function savedFundCodes() {
  try {
    const items = JSON.parse(localStorage.getItem(fundStorageKey) || "[]");
    return Array.isArray(items) ? items.filter(code => typeof code === "string" && /^\d+$/.test(code)).slice(0, 3) : [];
  } catch {
    return [];
  }
}

function saveFunds() {
  try { localStorage.setItem(fundStorageKey, JSON.stringify([...compare.keys()])); }
  catch { /* Comparison remains usable for this page session. */ }
}

function element(tag, content, className) {
  const node = document.createElement(tag);
  if (content != null) node.textContent = content;
  if (className) node.className = className;
  return node;
}

function dateLabel(value) {
  if (!value) return "Time unavailable";
  const date = new Date(value);
  return Number.isNaN(date.valueOf()) ? "Time unavailable" :
    new Intl.DateTimeFormat("en-IN", { dateStyle: "medium", timeStyle: "short", timeZone: "Asia/Kolkata" }).format(date) + " IST";
}

async function get(section, params) {
  const query = new URLSearchParams(params);
  const response = await fetch("/api/research/" + section + "?" + query, { signal: AbortSignal.timeout(18000) });
  if (!response.ok) throw new Error("Request failed");
  return response.json();
}

function empty(container, message) {
  container.replaceChildren(element("p", message));
}

function external(label, address) {
  const anchor = element("a", label);
  anchor.href = address;
  anchor.target = "_blank";
  anchor.rel = "noopener noreferrer";
  return anchor;
}

async function market() {
  const container = document.querySelector("#quote-grid");
  try {
    const rows = await get("market");
    container.replaceChildren(...rows.map(row => {
      const card = element("article", null, "quote-card");
      card.append(element("span", row.name));
      if (!row.data) {
        card.append(element("strong", row.status === "setup" ? "Feed setup" : "Unavailable"));
        if (row.name === "GIFT Nifty") card.append(external("NSE IX ↗", "https://www.nseix.com/"));
        return card;
      }
      const quote = row.data;
      card.append(element("strong", [quote.currency, formatNumber.format(quote.value)].filter(Boolean).join(" ")));
      if (quote.change != null) {
        const prefix = quote.change >= 0 ? "+" : "";
        card.append(element("span", prefix + quote.change.toFixed(2) + "% " + quote.change_label,
          quote.change >= 0 ? "positive" : "negative"));
      }
      if (quote.contract) card.append(element("small", quote.contract));
      card.append(element("small", (row.status === "cached" ? "Cached · " : "") + dateLabel(quote.as_of)));
      return card;
    }));
  } catch {
    empty(container, "Market quotes are temporarily unavailable.");
  }
}

function renderHeadline(item) {
  const card = element("article", null, "headline");
  const title = element("h3");
  title.append(item.url ? external(item.title, item.url) : element("span", item.title));
  card.append(title, element("p", [item.source, item.published ? dateLabel(item.published) : null].filter(Boolean).join(" · ")));
  if (item.impact) {
    card.append(element("p", item.impact.topic + " · " + item.impact.sectors),
      element("p", item.impact.explanation));
    const scenario = element("a", "Test portfolio impact →", "secondary");
    scenario.href = "/replay?source=paper&scenario=" + encodeURIComponent(item.impact.scenario);
    card.append(scenario);
  }
  return card;
}

let sampleActive = false;
const newsContainer = document.querySelector("#headline-list");
document.querySelector("#sample-news").addEventListener("click", () => {
  sampleActive = true;
  const sample = {
    title: "Conflict disrupts a major shipping route and pushes crude higher",
    source: "Illustrative scenario",
    impact: {
      topic: "Energy and shipping", sectors: "Energy · Transport · Industrials",
      explanation: "Check Brent and USD/INR, then compare who buys fuel, who produces it, and who can pass higher costs to customers.",
      scenario: "energy",
    },
  };
  newsContainer.prepend(renderHeadline(sample));
  document.querySelector("#sample-news").disabled = true;
});

async function news() {
  try {
    const result = await get("news");
    if (!sampleActive) newsContainer.replaceChildren();
    else newsContainer.querySelector(":scope > p")?.remove();
    if (result.data?.length) {
      if (result.status === "cached") newsContainer.append(element("p", "Cached feed · fetched " + dateLabel(result.fetched)));
      newsContainer.append(...result.data.map(renderHeadline));
    } else {
      newsContainer.append(element("p", result.status === "setup" ?
        "Set up the news provider to see dated headlines here." : "No headlines are available from the provider right now."));
    }
  } catch {
    if (sampleActive) newsContainer.append(element("p", "News feed unavailable."));
    else empty(newsContainer, "News feed unavailable.");
  }
}

function table(headers, rows) {
  const wrapper = element("div", null, "table-wrap");
  const grid = element("table");
  const headings = grid.createTHead().insertRow();
  headers.forEach(label => {
    const heading = element("th", label);
    heading.scope = "col";
    headings.append(heading);
  });
  const body = grid.createTBody();
  rows.forEach(row => {
    const tr = body.insertRow();
    row.forEach((value, index) => {
      const cell = element(index === 0 ? "th" : "td");
      if (index === 0) cell.scope = "row";
      if (value instanceof Node) cell.append(value);
      else cell.textContent = value;
      tr.append(cell);
    });
  });
  wrapper.append(grid);
  return wrapper;
}

const earningsContainer = document.querySelector("#earnings-data");
const fundContainer = document.querySelector("#fund-data");
let earningsVersion = 0;
let fundVersion = 0;
const crore = value => value == null ? "—" : formatNumber.format(value / 10000000);

async function earnings() {
  const version = ++earningsVersion;
  const symbol = document.querySelector("#company").value.trim().toUpperCase();
  const paperTicket = document.querySelector("#paper-company");
  const supported = [...document.querySelector("#companies").options].some(option => option.value === symbol);
  paperTicket.hidden = !supported;
  if (supported) {
    paperTicket.href = "/?symbol=" + encodeURIComponent(symbol) + "#trade";
    paperTicket.textContent = "Open " + symbol + " paper ticket →";
  }
  empty(earningsContainer, "Loading " + symbol + " quarterly results…");
  try {
    const result = await get("earnings", { symbol });
    if (version !== earningsVersion) return;
    if (!result.data?.length) {
      empty(earningsContainer, "Quarterly results are unavailable for " + symbol + ".");
      return;
    }
    const rows = result.data;
    const output = rows.map((row, index) => {
      const prior = rows[index + 1]?.revenue;
      const growth = row.revenue != null && prior > 0 ? formatNumber.format(100 * (row.revenue / prior - 1)) + "%" : "—";
      const margin = row.revenue > 0 && row.operating != null ?
        formatNumber.format(100 * row.operating / row.revenue) + "%" : "—";
      return [row.period, crore(row.revenue), growth, crore(row.operating), margin, crore(row.income),
        row.eps == null ? "—" : formatMoney.format(row.eps)];
    });
    const [latest,previous] = rows;
    const hasMargins = latest?.revenue > 0 && previous?.revenue > 0 && latest.income != null && previous.income != null;
    const decoder = hasMargins ? "Revenue " + (latest.revenue > previous.revenue ? "rose" : latest.revenue < previous.revenue ? "fell" : "was flat") +
      ". Net profit margin moved from " + formatNumber.format(100*previous.income/previous.revenue) + "% to " +
      formatNumber.format(100*latest.income/latest.revenue) + "%." : "Two comparable revenue and net income observations are needed.";
    earningsContainer.replaceChildren(
      element("p", decoder), external("Exchange financial results","https://www.nseindia.com/companies-listing/corporate-filings-financial-results"),
      element("p", symbol + " · " + (result.status === "cached" ? "Cached · " : "") + "fetched " + dateLabel(result.fetched)),
      table(["Quarter ended", "Revenue", "Revenue vs previous shown quarter", "Operating income", "Operating margin", "Net income", "Diluted EPS"], output));
  } catch {
    if (version === earningsVersion) empty(earningsContainer, "Quarterly results are temporarily unavailable.");
  }
}

function renderCompare() {
  const container = document.querySelector("#fund-comparison");
  const grid = element("div", null, "broker-grid");
  compare.forEach(fund => {
    const card = element("div", null, "quote-card");
    const remove = element("button", "Remove", "secondary");
    remove.type = "button";
    remove.setAttribute("aria-label", "Remove " + fund.name);
    remove.addEventListener("click", () => {
      compare.delete(fund.code);
      saveFunds();
      renderCompare();
    });
    card.append(element("span", fund.name), element("strong", formatMoney.format(fund.nav)),
      element("small", fund.house || "Mutual fund"), element("small", "NAV · " + fund.date), remove);
    grid.append(card);
  });
  container.replaceChildren();
  if (compare.size) container.append(grid);
  document.querySelectorAll("[data-fund]").forEach(button => {
    const selected = compare.has(button.dataset.fund);
    button.disabled = selected || compare.size >= 3;
    button.textContent = selected ? "Added" : "Compare";
  });
}

async function restoreFunds() {
  const codes = savedFundCodes();
  if (!codes.length) return;
  try {
    const result = await get("funds", { codes: codes.join(",") });
    if (!result.data?.length) return;
    result.data.forEach(fund => { if (compare.size < 3) compare.set(fund.code, fund); });
    renderCompare();
  } catch {
    // Keep the saved selection for a later refresh.
  }
}

async function funds() {
  const version = ++fundVersion;
  const q = document.querySelector("#fund-query").value;
  const terms = q.trim().toLowerCase().split(/\s+/);
  const archive = JSON.parse(document.querySelector("#offline-funds").textContent)
    .filter(fund => terms.every(term => (fund.name + " " + fund.code).toLowerCase().includes(term)));
  const fallback = {status:"archive", data:archive, total:archive.length};
  renderFundResults(fallback);
  fundContainer.prepend(element("small", "Checking AMFI for newer NAVs…"));
  try {
    const result = await get("funds", { q });
    if (version === fundVersion) renderFundResults(result);
  } catch {
    if (version === fundVersion) renderFundResults(fallback);
  }
}

function renderFundResults(result) {
    if (!result.data?.length) {
      empty(fundContainer, result.status === "archive" ? "No match in the seven-plan offline directory. Choose Browse all to see available schemes." : "No matching schemes. Try the AMFI code or a shorter name.");
      return;
    }
    const rows = result.data.map(fund => {
      const button = element("button", "Compare", "secondary");
      button.type = "button";
      button.dataset.fund = fund.code;
      button.setAttribute("aria-label", "Compare " + fund.name);
      button.addEventListener("click", () => {
        if (compare.size < 3) compare.set(fund.code, fund);
        saveFunds();
        renderCompare();
      });
      return [fund.name, fund.code, formatMoney.format(fund.nav), fund.date, button];
    });
    fundContainer.replaceChildren(
      element("p", result.status === "archive"
        ? "Offline directory · Historical fund-house NAVs. Check each valuation date."
        : (result.status === "cached" ? "Cached AMFI feed · " : "AMFI feed · ") + dateLabel(result.fetched)),
      element("small", "Showing " + rows.length + " of " + result.total + " matches"),
      table(["Scheme", "AMFI code", "NAV", "NAV date", "Compare"], rows));
    renderCompare();
}

document.querySelector("#earnings-form").addEventListener("submit", event => { event.preventDefault(); earnings(); });
document.querySelectorAll("[data-search]").forEach(button => button.addEventListener("click", () => {
  document.querySelector("#fund-query").value = button.dataset.search;
  funds();
}));
document.querySelector("#fund-form").addEventListener("submit", event => { event.preventDefault(); funds(); });
document.querySelector("#broker-form").addEventListener("submit", event => {
  event.preventDefault();
  const value = document.querySelector("#delivery-value").valueAsNumber;
  const groww = Math.min(Math.max(5, Math.min(20, value * 0.001)), value * 0.025);
  document.querySelector("#groww-cost").textContent = formatMoney.format(groww);
});

market();
news();
earnings();
restoreFunds();
funds();
setInterval(() => { if (!document.hidden) market(); }, 60000);
