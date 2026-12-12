(() => {
  const cards = document.querySelector("#ipo-cards");
  const status = cards.dataset.status;
  const rows = JSON.parse(document.querySelector("#ipo-records").textContent);
  let saved = [];
  try {
    const stored = JSON.parse(localStorage.getItem("finsight.ipos") || "[]");
    if (Array.isArray(stored)) saved = stored.filter(row => row && typeof row.name === "string");
  } catch (_) {}
  const money = new Intl.NumberFormat("en-IN", {style:"currency",currency:"INR"});
  function item(tag, text, cls) {
    const el = document.createElement(tag);
    el.textContent = text || "";
    if (cls) el.className = cls;
    return el;
  }
  function render() {
    cards.replaceChildren();
    const issues = status === "saved" ? saved : rows;
    if (!issues.length && !document.querySelector(".card h2")) {
      cards.append(item("p", status === "saved" ? "Save an issue to track its terms here." : "The provider returned no issues for this status."));
    }
    for (const issue of issues) {
      const card = item("article", "", "card full");
      const head = item("div", "", "heading");
      const watch = item("button", "", "secondary");
      const marked = saved.some(row => row.id === issue.id);
      watch.textContent = marked ? "★ Saved" : "☆ Save IPO";
      watch.setAttribute("aria-pressed", String(marked));
      watch.onclick = () => {
        saved = marked ? saved.filter(row => row.id !== issue.id) : [...saved, issue];
        try { localStorage.setItem("finsight.ipos", JSON.stringify(saved)); } catch (_) {}
        render();
      };
      head.append(item("h2", issue.name), watch);
      card.append(head, item("p", [issue.symbol, issue.type].filter(Boolean).join(" · ")));
      const facts = item("dl");
      for (const [label, value] of [["Price band (₹)",issue.band],["Lot size (shares)",issue.lot],["Opens",issue.open],["Closes",issue.close],["Listing date",issue.listing]]) {
        const pair = item("div");
        pair.append(item("dt",label),item("dd",String(value || "Awaited")));
        facts.append(pair);
      }
      card.append(facts);
      if (issue.cap > 0 && issue.lot > 0) {
        const planner = item("div","","ipo-planner");
        const label = item("label","Lots to estimate");
        const lots = document.createElement("input");
        Object.assign(lots,{type:"number",min:"1",max:"100000",step:"1",value:"1",required:true});
        label.append(lots);
        const total = item("output");
        total.setAttribute("aria-live","polite");
        function update() {
          const shares = issue.lot * lots.valueAsNumber;
          total.textContent = lots.validity.valid ? shares.toLocaleString("en-IN") + " shares · " + money.format(shares * issue.cap) + " at the upper price" : "Enter a whole number of lots.";
        }
        const listing = document.createElement("input");
        Object.assign(listing,{type:"number",min:"0",step:"0.01",value:String(issue.cap),required:true});
        const priceLabel = item("label","Hypothetical listing price (INR)");
        priceLabel.append(listing);
        const outcome = item("output");
        function simulate() {
          update();
          if (!lots.validity.valid || !listing.validity.valid) { outcome.textContent = "Check the price and whole lots."; return; }
          const shares = issue.lot * lots.valueAsNumber;
          outcome.textContent = "Zero allotment: full blocked amount released, gain ₹0. Full allotment: listing value " +
            money.format(shares*listing.valueAsNumber) + ", gain / loss " + money.format(shares*(listing.valueAsNumber-issue.cap)) + " before charges.";
        }
        planner.append(priceLabel,outcome);
        lots.oninput = simulate;
        listing.oninput = simulate;
        simulate();
        update();
        planner.append(label,total);
        card.append(planner);
      }
      if (issue.url && /^https?:\/\//i.test(issue.url)) {
        const a = item("a","View source details ↗","market-link");
        a.href = issue.url;
        card.append(a);
      }
      cards.append(card);
    }
  }
  render();
})();

(() => {
  const fields=["issue","listing","units"].map(id=>document.getElementById(id));
  const money=new Intl.NumberFormat("en-IN",{style:"currency",currency:"INR"});
  function calculate(){
    const [issue,listing,units]=fields.map(el=>el.valueAsNumber);
    document.querySelector("#premium-result").value=fields.every(el=>el.value!=="" && el.validity.valid)
      ? "Hypothetical move "+((listing/issue-1)*100).toFixed(2)+"% · Gross gain/loss "+money.format((listing-issue)*units)
      : "Enter valid prices and a positive whole share count.";
  }
  fields.forEach(el=>el.oninput=calculate);calculate();
})();
