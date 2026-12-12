/* Shared behaviour: theme toggle, IST clock + market status, live ticker, global search. */
(function () {
  "use strict";

  var FS = window.FS = {};
  FS.css = function (name) {
    return getComputedStyle(document.documentElement).getPropertyValue(name).trim();
  };
  FS.esc = function (s) {
    return String(s == null ? "" : s).replace(/[&<>"']/g, function (c) {
      return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c];
    });
  };
  FS.inr = function (n, d) {
    if (n == null || isNaN(n)) return "—";
    d = d == null ? 2 : d;
    return "₹" + Number(n).toLocaleString("en-IN", { minimumFractionDigits: d, maximumFractionDigits: d });
  };
  FS.debounce = function (fn, ms) {
    var t;
    return function () {
      var a = arguments, self = this;
      clearTimeout(t);
      t = setTimeout(function () { fn.apply(self, a); }, ms);
    };
  };

  /* ---------- theme toggle ---------- */
  var toggle = document.getElementById("theme-toggle");
  if (toggle) {
    toggle.addEventListener("click", function () {
      var next = document.documentElement.getAttribute("data-theme") === "dark" ? "light" : "dark";
      try { localStorage.setItem("fs-theme", next); } catch (e) {}
      document.documentElement.setAttribute("data-theme", next);
      if (document.querySelector("canvas")) location.reload();   // charts pick colours up on load
    });
  }

  /* ---------- flash messages fade away ---------- */
  setTimeout(function () {
    document.querySelectorAll(".flash").forEach(function (el) {
      el.style.transition = "opacity .5s"; el.style.opacity = "0";
      setTimeout(function () { el.remove(); }, 600);
    });
  }, 6000);

  /* ---------- live clock + NSE status (IST) ---------- */
  function updateClock() {
    var clock = document.getElementById("live-clock");
    if (!clock) return;
    var now = new Date();
    clock.textContent = now.toLocaleTimeString("en-IN", {
      timeZone: "Asia/Kolkata", hour12: true, hour: "2-digit", minute: "2-digit", second: "2-digit"
    }) + " IST";
    document.getElementById("live-date").textContent = now.toLocaleDateString("en-IN", {
      timeZone: "Asia/Kolkata", weekday: "long", day: "numeric", month: "long", year: "numeric"
    });
    var parts = new Intl.DateTimeFormat("en-US", {
      timeZone: "Asia/Kolkata", hour: "numeric", minute: "numeric", hour12: false, weekday: "short"
    }).formatToParts(now);
    var get = function (t) { return parts.filter(function (p) { return p.type === t; })[0].value; };
    var mins = (parseInt(get("hour"), 10) % 24) * 60 + parseInt(get("minute"), 10);
    var open = ["Sat", "Sun"].indexOf(get("weekday")) === -1 && mins >= 555 && mins <= 930; // 9:15-15:30
    var el = document.getElementById("market-status");
    if (el) {
      el.className = "market-status " + (open ? "open" : "closed");
      el.textContent = open ? "● NSE OPEN" : "● NSE CLOSED";
    }
  }
  updateClock();
  setInterval(updateClock, 1000);

  /* ---------- live ticker (indices + NIFTY 50) ---------- */
  function updateTicker() {
    var track = document.getElementById("ticker-track");
    if (!track) return;
    fetch("/api/market-pulse").then(function (r) { return r.json(); }).then(function (data) {
      if (!data.items || !data.items.length) {
        track.innerHTML = '<span class="ticker-item">Live market data unavailable right now.</span>';
        track.style.animation = "none";
        return;
      }
      var one = data.items.map(function (it) {
        var dir = it.change_pct > 0 ? "up" : it.change_pct < 0 ? "down" : "";
        var arrow = it.change_pct > 0 ? "▲" : it.change_pct < 0 ? "▼" : "•";
        var label = it.is_index ? "<strong>" + FS.esc(it.label) + "</strong>" : FS.esc(it.label);
        return '<span class="ticker-item ' + dir + '">' + label + " <b>₹" +
          it.price.toLocaleString("en-IN") + '</b> <span class="chg">' + arrow + " " +
          Math.abs(it.change_pct) + "%</span></span>";
      }).join("");
      track.style.animation = "";
      track.innerHTML = one + one;           // duplicated so the loop is seamless
      requestAnimationFrame(function () {    // constant, readable speed regardless of item count
        track.style.animationDuration = Math.max((track.scrollWidth / 2) / 55, 30) + "s";
      });
    }).catch(function () {
      track.innerHTML = '<span class="ticker-item">Live market data unavailable right now.</span>';
    });
  }
  updateTicker();
  setInterval(updateTicker, 30000);

  /* ---------- global search typeahead ---------- */
  function bindSearch(input) {
    var dd = input.parentElement.querySelector(".search-dropdown");
    if (!dd) return;
    var run = FS.debounce(function () {
      var q = input.value.trim();
      if (q.length < 2) { dd.hidden = true; return; }
      fetch("/api/search?q=" + encodeURIComponent(q)).then(function (r) { return r.json(); }).then(function (d) {
        var html = "";
        if (d.stocks.length) {
          html += '<div class="search-group">Stocks</div>' + d.stocks.map(function (s) {
            return '<a class="search-item" href="/stock/' + encodeURIComponent(s.symbol) + '"><b>' +
              FS.esc(s.symbol) + "</b><span>" + FS.esc(s.name) + "</span></a>";
          }).join("");
        }
        if (d.funds.length) {
          html += '<div class="search-group">Mutual funds</div>' + d.funds.map(function (f) {
            return '<a class="search-item" href="/fund/' + encodeURIComponent(f.code) + '"><span class="grow">' +
              FS.esc(f.name) + "</span></a>";
          }).join("");
        }
        dd.innerHTML = html || '<div class="search-group">No matches</div>';
        dd.hidden = false;
      }).catch(function () { dd.hidden = true; });
    }, 250);
    input.addEventListener("input", run);
    input.addEventListener("keydown", function (e) {
      if (e.key === "Enter" && input.value.trim()) {
        window.location = "/markets?q=" + encodeURIComponent(input.value.trim());
      }
    });
    document.addEventListener("click", function (e) {
      if (!input.parentElement.contains(e.target)) dd.hidden = true;
    });
  }
  ["global-search", "hero-search"].forEach(function (id) {
    var el = document.getElementById(id);
    if (el) bindSearch(el);
  });
})();
