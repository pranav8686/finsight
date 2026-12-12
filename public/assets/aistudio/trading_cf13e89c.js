(() => {
  const panel = document.querySelector("#instrument-research");
  const symbol = encodeURIComponent(panel.dataset.symbol);
  const quantity = document.querySelector("#quantity");
  const pnl = document.querySelector("#sell-pl");
  const money = new Intl.NumberFormat("en-IN", {style:"currency",currency:"INR"});
  function estimate() {
    const units = quantity.valueAsNumber, held = Number(pnl.dataset.held);
    pnl.value = units > 0 && Number.isInteger(units) && units <= held ?
      money.format((units * Number(quantity.form.dataset.price) - Math.floor(units * Number(pnl.dataset.cost) / held)) / 100) :
      held ? "Available units: " + held : "No units held";
  }
  estimate();
  quantity.addEventListener("input", estimate);
  const news = document.querySelector("#stock-news");
  fetch("/api/research/stories/" + symbol).then(r => r.json()).then(result => {
    news.replaceChildren();
    if (!result.data?.length) news.textContent = result.status === "unavailable" ? "News feed unavailable." : "No matching headlines this week.";
    for (const story of result.data || []) {
      const p = document.createElement("p"), a = document.createElement("a"), date = document.createElement("small");
      a.href = story.url; a.textContent = story.title; date.textContent = story.date;
      p.append(a,date); news.append(p);
    }
  }).catch(() => { news.textContent = "News feed unavailable."; });
  const scale = document.querySelector("#candle-scale");
  if (!scale) return;
  const canvas = document.querySelector("#candles"), wrap = canvas.parentElement;
  const status = document.querySelector("#candle-status"), details = document.querySelector("#ohlc");
  let bars = [], version = 0;
  const practice = document.querySelector("#candle-practice"), controls = document.querySelector("#practice-controls");
  const feedback = document.querySelector("#practice-balance"), next = document.querySelector("#practice-next");
  let allBars = [], cash, held, basis, realized;
  function mark() { return Math.round(bars[bars.length-1][4]*100); }
  function balance(message) {
    feedback.textContent = [message, "Cash "+money.format(cash/100), held+" shares",
      "Open P/L "+money.format((held*mark()-basis)/100), "Realized P/L "+money.format(realized/100)].filter(Boolean).join(" · ");
    next.disabled = bars.length >= allBars.length;
  }
  document.querySelector("#start-practice").onclick = () => {
    controls.hidden=false; cash=10000000; held=0; basis=0; realized=0;
    bars=allBars.slice(0,Math.min(5,allBars.length-1)); draw(); detail(bars.at(-1)); balance("Practice started");
  };
  function practiceTrade(buy) {
    const qty=document.querySelector("#practice-units").valueAsNumber, amount=qty*mark();
    if (!Number.isSafeInteger(qty) || qty<1) return balance("Enter whole shares");
    if (buy && amount>cash) return balance("Insufficient cash");
    if (!buy && qty>held) return balance("Insufficient shares");
    if (buy) {cash-=amount; held+=qty; basis+=amount;}
    else {
      const released=Math.floor(basis*qty/held);
      realized+=amount-released; basis-=released; held-=qty; cash+=amount;
    }
    balance((buy?"Bought ":"Sold ")+qty+" at "+money.format(mark()/100));
  }
  document.querySelector("#practice-buy").onclick=()=>practiceTrade(true);
  document.querySelector("#practice-sell").onclick=()=>practiceTrade(false);
  next.onclick=()=>{bars=allBars.slice(0,bars.length+1);draw();detail(bars.at(-1));balance("");};
  function detail(bar) {
    details.textContent = new Date(bar[0]*1000).toLocaleString("en-IN",{timeZone:"Asia/Kolkata"}) + " IST · " +
      ["Open","High","Low","Close"].map((label,i) => label+" "+money.format(bar[i+1])).join(" · ");
  }
  function draw() {
    if (!bars.length) return;
    const w = wrap.clientWidth, h = wrap.clientHeight, ratio = devicePixelRatio || 1;
    canvas.width = w*ratio; canvas.height = h*ratio;
    const ctx = canvas.getContext("2d"); ctx.scale(ratio,ratio);
    const low = Math.min(...bars.map(b=>b[3])), high = Math.max(...bars.map(b=>b[2]));
    const y = price => 8+(high-price)*(h-16)/(high-low || 1);
    const step = w/bars.length, colors = getComputedStyle(document.documentElement);
    bars.forEach(([,open,hi,lo,close], i) => {
      const x = (i+.5)*step;
      ctx.strokeStyle = ctx.fillStyle = colors.getPropertyValue(close>=open?"--mint":"--red");
      ctx.beginPath(); ctx.moveTo(x,y(hi)); ctx.lineTo(x,y(lo)); ctx.stroke();
      ctx.fillRect(x-step*.32, Math.min(y(open),y(close)),step*.64,Math.max(1,Math.abs(y(open)-y(close))));
    });
  }
  async function reload() {
    const request = ++version;
    practice.hidden=true; controls.hidden=true; allBars=[]; bars=[]; wrap.hidden=true; details.textContent=""; status.textContent="Loading candles…";
    try {
      const result = await (await fetch("/api/research/candles/"+symbol+"/"+scale.value)).json();
      if (request !== version) return;
      if (!result.data?.length) throw Error();
      bars=result.data; allBars=bars; practice.hidden=bars.length<2; wrap.hidden=false;
      status.textContent=(result.status==="cached"?"Cached · ":"")+"Yahoo Finance · Market candles may be delayed. Paper orders use the separate replay price.";
      draw(); detail(bars[bars.length-1]);
    } catch { if (request===version) status.textContent="Market candles unavailable for this interval."; }
  }
  canvas.addEventListener("pointermove", event => { if (bars.length) detail(bars[Math.max(0,Math.min(bars.length-1,Math.floor(event.offsetX*bars.length/canvas.clientWidth)))]); });
  scale.addEventListener("change",reload); new ResizeObserver(draw).observe(wrap);
  document.addEventListener("finsight-theme",draw); reload();
})();
