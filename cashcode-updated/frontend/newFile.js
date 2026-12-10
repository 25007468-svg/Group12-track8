(function () {
  "use strict";
  /* ============================================================
     CashCode frontend - visualization only.
     Every number comes from the Java backend (GET /api/summary).
     This script renders results and sends user actions to the API.
     ============================================================ */
  /* ---------- Visual configuration (colors/icons live here) ---------- */
  var CURRENCIES = {
    BDT: { label: "\u09F3 Taka (BDT)" },
    MYR: { label: "RM Ringgit (MYR)" },
    SGD: { label: "S$ Dollar (SGD)" },
    USD: { label: "$ Dollar (USD)" },
    INR: { label: "\u20B9 Rupee (INR)" },
    EUR: { label: "\u20AC Euro (EUR)" },
    GBP: { label: "\u00A3 Pound (GBP)" }
  };
  var CATEGORIES = [
    { name: "Housing", color: "#ab8bff", icon: "\u2302", type: "Need" },
    { name: "Food", color: "#ff914d", icon: "\u2615", type: "Need" },
    { name: "Bills", color: "#3ec6c6", icon: "\u2261", type: "Need" },
    { name: "Transport", color: "#ffc75e", icon: "\u2197", type: "Need" },
    { name: "Education", color: "#67b7ff", icon: "\u25A4", type: "Need" },
    { name: "Shopping", color: "#ff6f73", icon: "\u25A1", type: "Want" },
    { name: "Entertainment", color: "#45d6a0", icon: "\u266B", type: "Want" },
    { name: "Other", color: "#8c98aa", icon: "\u25C9", type: "Want" }
  ];
  function catOf(name) { for (var i = 0; i < CATEGORIES.length; i++) if (CATEGORIES[i].name === name) return CATEGORIES[i]; return CATEGORIES[CATEGORIES.length - 1]; }

  /* ---------- Frontend state ---------- */
  var data = null; // latest /api/summary payload
  var editingId = null;
  var planTimer = null;
  var token = localStorage.getItem("cashcode-token") || "";
  var profileEmail = "";

  /* ---------- Formatting helpers (presentation only) ---------- */
  function $(id) { return document.getElementById(id); }
  function sym() { return (data && data.plan && data.plan.symbol) || "RM"; }
  function money(v) {
    var n = Number(v) || 0;
    var s = Math.abs(n).toLocaleString("en-US", { minimumFractionDigits: (Math.abs(n) % 1 > 0.004) ? 2 : 0, maximumFractionDigits: 2 });
    return (n < 0 ? "\u2212 " : "") + sym() + " " + s;
  }
  function moneyShort(v) {
    var n = Number(v) || 0;
    if (Math.abs(n) >= 1000) return sym() + " " + (Math.round(n / 100) / 10).toLocaleString("en-US") + "k";
    return money(n);
  }
  function escapeHtml(v) { return String(v).replace(/[&<>"']/g, function (c) { return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]; }); }
  function monthLabel(m) {
    if (!m) return "";
    var d = new Date(m + "-02T12:00:00");
    return isNaN(d.getTime()) ? m : d.toLocaleDateString("en-GB", { month: "long", year: "numeric" });
  }
  function formatDate(v) {
    var d = new Date(v + "T12:00:00");
    return isNaN(d.getTime()) ? v : d.toLocaleDateString("en-GB", { day: "2-digit", month: "short", year: "numeric" });
  }
  function todayStr() { return new Date().toISOString().slice(0, 10); }
  var toastTimer = null;
  function showToast(msg) {
    var t = $("toast"); t.textContent = msg; t.classList.add("show");
    clearTimeout(toastTimer); toastTimer = setTimeout(function () { t.classList.remove("show"); }, 2800);
  }

  /* ---------- API ---------- */
  function api(path, options, skipToken) {
    var opts = options || {};
    opts.headers = { "Content-Type": "application/json" };
    if (!skipToken && token) opts.headers["X-Auth-Token"] = token;
    if (opts.body && typeof opts.body !== "string") opts.body = JSON.stringify(opts.body);
    return fetch(path, opts).then(function (r) {
      return r.json().catch(function () { return {}; }).then(function (j) {
        if (!r.ok) throw new Error(j && j.error ? j.error : "Request failed (" + r.status + ")");
        return j;
      });
    });
  }
  function banner(show, msg) {
    var b = $("api-banner"); if (!b) return;
    b.style.display = show ? "" : "none";
    if (show) b.textContent = "Backend not reachable" + (msg ? ": " + msg : "") + " - start it with  java -cp backend CashCodeServer  then reload.";
  }
  function refresh() {
    return api("/api/summary").then(function (d) {
      data = d; banner(false); syncControls(); renderAll();
    }).catch(function (e) {
      if (e.message.indexOf("401") > -1 || e.message.indexOf("logged in") > -1) { window.location.href = "/login.html"; }
      else { data = null; banner(true, e.message); }
    });
  }
  function act(promise, okMsg) {
    return promise.then(function (d) {
      data = d; banner(false); syncControls(); renderAll();
      if (okMsg) showToast(okMsg);
      return d;
    }).catch(function (e) { showToast(e.message); return null; });
  }

  /* ============================================================
     SESSION (login and signup live on login.html / auth.js)
     ============================================================ */
  function logout() {
    api("/api/logout", { method: "POST" }).catch(function () { });
    localStorage.removeItem("cashcode-token");
    window.location.href = "/login.html"; // back to the login page
  }

  /* ---------- Navigation (dashboard pages) ---------- */
  var PAGE_LABELS = { dashboard: "Dashboard", add: "Add Expense", transactions: "Transactions", insights: "Insights", reports: "Reports", settings: "Settings" };
  function setPage(page) {
    document.querySelectorAll(".page-view").forEach(function (s) { s.classList.toggle("active", s.id === "page-" + page); });
    document.querySelectorAll(".nav-item[data-page]").forEach(function (b) { b.classList.toggle("active", b.dataset.page === page); });
    $("crumb").textContent = PAGE_LABELS[page] || "Dashboard";
    window.scrollTo({ top: 0, behavior: "smooth" });
    if (page === "transactions") renderTransactions();
    if (page === "insights") markInsightsViewed();
  }
  function insightsSignature() {
    return data && data.flagged ? data.flagged.map(function (t) { return t.id; }).sort(function (a, b) { return a - b; }).join(",") : "";
  }
  function insightsSeenKey() { return "cashcode-insights-seen:" + profileEmail + ":" + (data ? data.plan.month : ""); }
  function updateInsightsDot() {
    if (!data) return;
    $("nav-alert-dot").style.display = data.flagged.length && localStorage.getItem(insightsSeenKey()) !== insightsSignature() ? "" : "none";
  }
  function markInsightsViewed() {
    if (!data || !profileEmail) return;
    localStorage.setItem(insightsSeenKey(), insightsSignature());
    updateInsightsDot();
  }
  document.querySelectorAll(".nav-item[data-page]").forEach(function (b) { b.addEventListener("click", function () { setPage(b.dataset.page); }); });
  document.querySelectorAll("[data-go]").forEach(function (b) { b.addEventListener("click", function (e) { e.preventDefault(); setPage(b.dataset.go); }); });

  /* ---------- Controls ---------- */
  function fillCurrencySelect(sel, value) {
    sel.innerHTML = Object.keys(CURRENCIES).map(function (code) {
      return '<option value="' + code + '"' + (code === value ? " selected" : "") + '>' + escapeHtml(CURRENCIES[code].label) + "</option>";
    }).join("");
  }
  function syncControls() {
    if (!data) return;
    ["top-currency", "plan-currency", "settings-currency"].forEach(function (id) { $(id).value = data.plan.currency; });
    $("plan-month").value = data.plan.month;
    $("settings-month").value = data.plan.month;
    $("filter-month").value = data.plan.month;
    var firstDay = data.plan.month + "-01";
    var lastDay = data.plan.month + "-" + new Date(Number(data.plan.month.slice(0, 4)), Number(data.plan.month.slice(5, 7)), 0).getDate();
    ["filter-date-from", "filter-date-to"].forEach(function (id) {
      $(id).min = firstDay; $(id).max = lastDay;
      if ($(id).value && ($(id).value < firstDay || $(id).value > lastDay)) $(id).value = "";
    });
    $("plan-income").value = data.plan.income;
    $("settings-income").value = data.plan.income;
    $("plan-goal").value = data.plan.goal;
    $("settings-goal").value = data.plan.goal;
    $("income-symbol").textContent = sym();
    $("form-symbol").textContent = sym();
  }
  function applyPlan(fromSettings) {
    var payload = {
      income: (fromSettings ? $("settings-income") : $("plan-income")).value,
      month: (fromSettings ? $("settings-month") : $("plan-month")).value,
      goal: (fromSettings ? $("settings-goal") : $("plan-goal")).value,
      currency: (fromSettings ? $("settings-currency") : $("plan-currency")).value
    };
    act(api("/api/plan", { method: "POST", body: payload }), fromSettings ? "Monthly plan saved - dashboard updated." : null);
  }
  $("plan-form").addEventListener("submit", function (e) { e.preventDefault(); });
  ["plan-month", "plan-income", "plan-currency", "plan-goal"].forEach(function (id) {
    $(id).addEventListener("change", function () { applyPlan(false); });
    $(id).addEventListener("input", function () {
      if (id !== "plan-income" && id !== "plan-goal") return;
      clearTimeout(planTimer);
      planTimer = setTimeout(function () { applyPlan(false); }, 500);
    });
  });
  $("top-currency").addEventListener("change", function () {
    act(api("/api/plan", { method: "POST", body: { currency: this.value } }));
  });
  $("save-settings").addEventListener("click", function () { applyPlan(true); setPage("dashboard"); });

  /* ---------- Renders (all values from the backend payload) ---------- */
  function renderAll() {
    if (!data) return;
    renderSummary(); renderChart(); renderDonut(); renderRule(); renderRecent(); renderRisk(); renderTip(); renderTransactions(); renderInsights(); renderReports();
  }

  function renderSummary() {
    var spent = data.spent, income = data.plan.income, remaining = data.remaining;
    var days = data.daysElapsed, daysLeft = data.daysLeft;
    var lbl = monthLabel(data.plan.month);
    $("today-label").textContent = lbl.toUpperCase();
    $("income-foot").innerHTML = income > 0
      ? '<span class="tiny-status neutral">\u25CF</span> Your planned income for <span id="income-month-label">' + escapeHtml(lbl) + '</span>'
      : 'Set your monthly income above to calculate your budget.';
    $("facts-month").textContent = lbl;
    $("footer-note").textContent = (lbl + " \u00B7 SPEND CALCULATOR").toUpperCase();
    $("income-value").innerHTML = income > 0 ? money(income) + '<span class="metric-period"> / month</span>' : 'Not set';
    $("spent-value").textContent = money(spent);
    $("spent-foot").innerHTML = income > 0
      ? '<span class="tiny-status up" id="spent-pct">' + data.spentPct + '% </span> of income spent'
      : 'Set income to see the percentage spent.';
    var rem = $("remaining-value");
    rem.textContent = money(remaining);
    rem.className = "metric " + (remaining < 0 ? "red-text" : "green-text");
    $("remaining-foot").innerHTML = income <= 0
      ? 'Set income to calculate your remaining budget.'
      : remaining < 0
        ? '<span class="tiny-status up">\u25CF Over budget</span> by ' + money(-remaining)
        : '<span class="tiny-status good">\u25CF On track</span> ' + data.savedPct + '% of income left';
    $("daily-value").textContent = money(data.avgPerDay);
    $("daily-foot").textContent = "Average over " + days + " day" + (days === 1 ? "" : "s") + " \u00B7 " + daysLeft + " day" + (daysLeft === 1 ? "" : "s") + " left in " + lbl.split(" ")[0];
    $("savings-chip-label").textContent = income > 0 ? "Savings rate now:" : "Set income to calculate savings rate:";
    $("savings-rate-chip").textContent = income > 0 ? data.savingsRate + "%" + (data.plan.goal ? " (goal " + data.plan.goal + "%)" : "") : "\u2014";
    var pct = income > 0 ? Math.min(100, data.spentPct || 0) : 0;
    $("mini-percent").textContent = income > 0 ? pct + "%" : "\u2014";
    $("mini-progress").style.width = pct + "%";
    $("mini-caption").textContent = income > 0 ? money(spent) + " of " + money(income) + " used" : "Set your monthly income";
    var biggest = data.biggest, top = data.categories[0] || null;
    $("fact-biggest").textContent = biggest ? money(biggest.amount) : money(0);
    $("fact-biggest-name").textContent = biggest ? biggest.name : "No expenses yet";
    $("fact-top").textContent = top ? top.name : "\u2014";
    $("fact-top-share").textContent = top ? top.pct + "% of spending" : "\u2014";
    $("fact-avg").textContent = money(data.avgPerDay);
    $("fact-days").textContent = days + " days elapsed";
    $("fact-safe").textContent = data.safePerDay == null ? "\u2014" : money(data.safePerDay);
    $("fact-days-left").textContent = daysLeft > 0 ? daysLeft + " days remaining" : "month complete";
    $("fact-count").textContent = data.transactions.length;
    $("side-so-far").textContent = income > 0
      ? "You have spent " + money(spent) + " of " + money(income) + " in " + lbl + " (" + data.transactions.length + " expenses). " + money(Math.max(0, remaining)) + " remains."
      : "You have spent " + money(spent) + " in " + lbl + " (" + data.transactions.length + " expenses). Set your monthly income to see what remains.";
  }

  function renderChart() {
    var period = $("chart-period").value;
    var series = period === "week" ? data.week : data.daily;
    var values = series.map(function (d) { return d.amount; });
    var labels;
    if (period === "week") {
      labels = series.map(function (d) { return new Date(d.date + "T12:00:00").toLocaleDateString("en-GB", { weekday: "short" }); });
      $("chart-subtitle").textContent = "Your spending over the last 7 active days";
    } else {
      labels = ["1", "5", "10", "15", "20", "25", String(data.daysInMonth)];
      $("chart-subtitle").textContent = "Your daily and cumulative spending in " + monthLabel(data.plan.month);
    }
    var periodTotal = values.reduce(function (a, b) { return a + b; }, 0);
    $("chart-total").textContent = money(periodTotal);
    var maxV = Math.max.apply(null, values.concat([40]));
    var chartMax = Math.ceil(maxV / 40) * 40;
    var yv = [chartMax, chartMax * .75, chartMax * .5, chartMax * .25, 0];
    $("y-labels").innerHTML = yv.map(function (v) { return "<span>" + moneyShort(v) + "</span>"; }).join("");
    $("bars").innerHTML = values.map(function (v, i) {
      return '<div class="bar" style="height:' + Math.max(v > 0 ? 4 : 0, v / chartMax * 100) + '%" title="' + escapeHtml(labels.length === values.length ? labels[i] : "Day " + (i + 1)) + ": " + money(v) + '"></div>';
    }).join("");
    $("x-labels").innerHTML = labels.map(function (l) { return "<span>" + l + "</span>"; }).join("");
    var cum = 0, points = values.map(function (v, i) {
      cum += v;
      var x = values.length === 1 ? 340 : i * 680 / (values.length - 1);
      var y = periodTotal > 0 ? 180 - (cum / periodTotal) * 150 : 180;
      return [x, y];
    });
    var path = points.map(function (p, i) { return (i ? "L" : "M") + p[0].toFixed(1) + "," + p[1].toFixed(1); }).join(" ");
    $("line-path").setAttribute("d", path || "M0,180");
    $("area-path").setAttribute("d", (path || "M0,180") + " L680,190 L0,190 Z");
    $("line-dots").innerHTML = points.filter(function (_, i) { return values.length < 10 || i % 4 === 0 || i === values.length - 1; })
      .map(function (p) { return '<circle cx="' + p[0].toFixed(1) + '" cy="' + p[1].toFixed(1) + '" r="3.4" fill="#111827" stroke="#ff9853" stroke-width="2"/>'; }).join("");
  }
  $("chart-period").addEventListener("change", renderChart);

  function renderDonut() {
    var cats = data.categories, spent = data.spent;
    var donut = $("donut");
    if (!cats.length || spent <= 0) {
      donut.style.background = "#202a3b";
      $("donut-total").textContent = money(0);
      $("category-legend").innerHTML = '<div class="empty-note">No expenses yet this month.<br>Add one to see your breakdown.</div>';
      return;
    }
    var start = 0, stops = cats.map(function (c) {
      var from = start; start += c.amount / spent * 100;
      return catOf(c.name).color + " " + from.toFixed(2) + "% " + start.toFixed(2) + "%";
    }).join(",");
    donut.style.background = "conic-gradient(" + stops + ")";
    $("donut-total").textContent = money(spent);
    $("category-legend").innerHTML = cats.map(function (c) {
      var cc = catOf(c.name);
      return '<div class="category-item"><i class="category-color" style="background:' + cc.color + '"></i><b>' + escapeHtml(c.name) + '</b><small>' + money(c.amount) + ' (' + c.pct + '%)</small></div>';
    }).join("");
  }

  function renderRule() {
    var income = data.plan.income;
    var rows = [
      { label: "Needs", target: 50, amount: data.needs, pct: data.needsPct, color: "#67b7ff", note: "Housing, food, bills, transport, education" },
      { label: "Wants", target: 30, amount: data.wants, pct: data.wantsPct, color: "#ffc75e", note: "Shopping, entertainment and extras" },
      { label: "Savings", target: data.plan.goal || 20, amount: data.saved, pct: data.savedPct, color: "#45d6a0", note: "What is left of your income - goal " + (data.plan.goal || 20) + "%", isGoal: true }
    ];
    $("rule-rows").innerHTML = rows.map(function (r) {
      var pct = income > 0 ? r.pct : 0;
      var width = income > 0 ? Math.min(100, pct) : 0;
      var over = !r.isGoal && pct > r.target;
      var status = income <= 0 ? '<span class="warn">Set income to calculate</span>' : r.isGoal
        ? (pct >= r.target ? '<span class="good">Goal reached</span>' : '<span class="warn">' + (r.target - pct) + '% to your goal</span>')
        : (over ? '<span class="up">' + (pct - r.target) + '% over the guide</span>' : '<span class="good">Within the guide</span>');
      return '<div class="rule-row"><div class="rule-head"><span><b>' + r.label + '</b> \u00B7 target ' + r.target + '%</span><span>' + money(r.amount) + ' \u00B7 ' + (income > 0 ? pct + '%' : '\u2014') + ' &nbsp;' + status + '</span></div>'
        + '<div class="rule-track"><div class="rule-fill" style="width:' + width + '%;background:' + r.color + '"></div><i class="rule-target" style="left:' + r.target + '%"></i></div>'
        + '<div class="rule-note">' + escapeHtml(r.note) + '</div></div>';
    }).join("");
  }

  function renderRecent() {
    var tx = data.transactions;
    if (!tx.length) { $("recent-list").innerHTML = '<div class="empty-note">No transactions yet. Add your first expense to get started.</div>'; return; }
    $("recent-list").innerHTML = tx.slice(0, 5).map(function (t) {
      var c = catOf(t.category);
      return '<div class="transaction-row"><div class="transaction-primary"><span class="transaction-icon">' + c.icon + '</span><span style="min-width:0"><span class="transaction-name">' + escapeHtml(t.name) + (t.flagged ? '<span class="flag-tag">FLAGGED</span>' : "") + '</span><span class="transaction-sub">' + escapeHtml(t.category) + ' \u00B7 ' + formatDate(t.date) + '</span></span></div><span class="transaction-amount">\u2212 ' + money(t.amount) + '</span></div>';
    }).join("");
  }

  function renderRisk() {
    var flagged = data.flagged;
    var panel = $("risk-panel");
    updateInsightsDot();
    if (!flagged.length) {
      panel.style.display = "none";
      return;
    }
    panel.style.display = "";
    var f = flagged[0];
    $("risk-count").textContent = flagged.length === 1 ? "1 unusual expense detected" : flagged.length + " unusual expenses detected";
    $("risk-detail").textContent = " " + f.name + " (" + money(f.amount) + ") is above your usual amount for " + f.category + ".";
  }
  $("risk-view-btn").addEventListener("click", function () {
    var flagged = data.flagged;
    if (!flagged.length) { setPage("insights"); return; }
    var f = flagged[0];
    $("dialog-message").textContent = f.name + " (" + money(f.amount) + ", " + formatDate(f.date) + ") is higher than your usual " + f.category.toLowerCase() + " expense" + (f.avgPeers ? " of about " + money(f.avgPeers) : "") + ". If it was planned, no action is needed - otherwise it is worth a quick review.";
    $("risk-dialog").showModal();
  });
  document.querySelector(".dialog-close").addEventListener("click", function () { $("risk-dialog").close(); });
  document.querySelector(".dialog-done").addEventListener("click", function () { $("risk-dialog").close(); });
  $("risk-dialog").addEventListener("click", function (e) { if (e.target === this) this.close(); });

  function renderTip() {
    var spent = data.spent, biggest = data.biggest, cats = data.categories;
    if (!biggest) {
      $("quick-tip-title").textContent = "Nothing tracked yet";
      $("quick-tip").textContent = "Add your first expense for " + monthLabel(data.plan.month) + " and CashCode will surface your biggest expense, top category and saving ideas here.";
      return;
    }
    $("quick-tip-title").textContent = "Biggest expense: " + biggest.name;
    var top = cats[0];
    $("quick-tip").textContent = biggest.name + " cost " + money(biggest.amount) + " - " + (spent > 0 ? Math.round(biggest.amount / spent * 100) : 0) + "% of everything you spent this month. "
      + (top ? top.name + " is your top category at " + money(top.amount) + ". " : "")
      + "Trimming your top category by just 10% would free up " + money((top ? top.amount : 0) * 0.10) + " this month.";
  }

  function renderTransactions() {
    var filter = $("filter-category").value || "all";
    var q = ($("filter-search").value || "").trim().toLowerCase();
    var from = $("filter-date-from").value;
    var to = $("filter-date-to").value;
    var tx = data.transactions.filter(function (t) {
      return (filter === "all" || t.category === filter)
        && (!q || t.name.toLowerCase().indexOf(q) > -1 || t.category.toLowerCase().indexOf(q) > -1)
        && (!from || t.date >= from) && (!to || t.date <= to);
    });
    $("transaction-count").textContent = tx.length + " of " + data.transactions.length + " transactions \u00B7 " + monthLabel(data.plan.month);
    if (!tx.length) {
      $("transaction-rows").innerHTML = '<tr><td colspan="7"><div class="empty-note">No expenses match. Try a different filter, or add a new expense.</div></td></tr>';
    } else {
      $("transaction-rows").innerHTML = tx.map(function (t) {
        var c = catOf(t.category);
        return '<tr><td data-label="Transaction"><div class="table-transaction"><span class="transaction-icon">' + c.icon + '</span><span><b>' + escapeHtml(t.name) + (t.flagged ? ' <span class="flag-tag">FLAGGED</span>' : "") + '</b><small>' + (t.flagged ? "Unusual amount flagged" : "Student expense") + '</small></span></div></td>'
          + '<td data-label="Category"><span class="category-pill">' + escapeHtml(t.category) + '</span></td>'
          + '<td data-label="Type"><span class="type-pill ' + (c.type === "Need" ? "type-need" : "type-want") + '">' + c.type + '</span></td>'
          + '<td data-label="Date">' + formatDate(t.date) + '</td>'
          + '<td data-label="Payment">' + escapeHtml(t.method) + '</td>'
          + '<td data-label="Amount" class="right">\u2212 ' + money(t.amount) + '</td>'
          + '<td class="right"><button class="row-delete" type="button" data-edit="' + t.id + '" aria-label="Edit ' + escapeHtml(t.name) + '">\u270E</button><button class="row-delete" type="button" data-delete="' + t.id + '" aria-label="Delete ' + escapeHtml(t.name) + '">\u00D7</button></td></tr>';
      }).join("");
    }
    var shownTotal = tx.reduce(function (s, t) { return s + t.amount; }, 0);
    $("table-total-label").textContent = "Total shown (" + tx.length + ")";
    $("table-total-value").textContent = money(shownTotal);
    document.querySelectorAll("[data-delete]").forEach(function (btn) {
      btn.addEventListener("click", function () {
        var id = Number(this.dataset.delete);
        var removed = data.transactions.filter(function (t) { return t.id === id; })[0];
        if (editingId === id) clearEdit();
        act(api("/api/transactions/" + id, { method: "DELETE" }), "Deleted: " + (removed ? removed.name : "expense"));
      });
    });
    document.querySelectorAll("[data-edit]").forEach(function (btn) {
      btn.addEventListener("click", function () { startEdit(Number(this.dataset.edit)); });
    });
  }
  $("filter-category").addEventListener("change", renderTransactions);
  $("filter-search").addEventListener("input", renderTransactions);
  $("filter-date-from").addEventListener("change", renderTransactions);
  $("filter-date-to").addEventListener("change", renderTransactions);
  $("filter-month").addEventListener("change", function () {
    if (!this.value || this.value === data.plan.month) return;
    $("filter-date-from").value = "";
    $("filter-date-to").value = "";
    act(api("/api/plan", { method: "POST", body: { month: this.value } }));
  });

  function renderInsights() {
    var spent = data.spent, income = data.plan.income;
    var top = data.categories[0] || null;
    var biggest = data.biggest;
    if (top) {
      $("insight-headline").textContent = "Your " + top.name.toLowerCase() + " spending leads this month";
      $("insight-summary").textContent = "You have spent " + money(top.amount) + " on " + top.name.toLowerCase() + " in " + monthLabel(data.plan.month) + ", which is " + top.pct + "% of your total spending of " + money(spent) + ". Keeping an eye on this one category has the biggest effect on your remaining balance of " + money(income - spent) + ".";
      $("insight-stat-label").textContent = top.name.toUpperCase() + " SPENDING";
      $("insight-stat-value").textContent = money(top.amount);
      $("insight-stat-note").textContent = top.pct + "% of total expenses";
    } else {
      $("insight-headline").textContent = "No spending tracked yet";
      $("insight-summary").textContent = "Add expenses for " + monthLabel(data.plan.month) + " and your personalised summary will appear here.";
      $("insight-stat-label").textContent = "TOP CATEGORY";
      $("insight-stat-value").textContent = money(0);
      $("insight-stat-note").textContent = "Nothing recorded yet";
    }
    if (biggest) {
      $("biggest-meta").textContent = biggest.category + " \u00B7 " + formatDate(biggest.date) + " \u00B7 " + biggest.method;
      $("biggest-amount").textContent = money(biggest.amount);
      $("biggest-note").textContent = "That single purchase is " + (spent > 0 ? Math.round(biggest.amount / spent * 100) : 0) + "% of your month's spending. If purchases like this repeat weekly, they would add up to about " + money(biggest.amount * 4) + " a month.";
    } else {
      $("biggest-meta").textContent = "\u2014"; $("biggest-amount").textContent = money(0); $("biggest-note").textContent = "No expenses recorded yet.";
    }
    $("saving-tip").textContent = income <= 0
      ? "Set your monthly income to calculate how spending changes your savings rate."
      : top
        ? "Cutting " + top.name.toLowerCase() + " spending by 10% (" + money(top.amount * 0.10) + ") would lift your savings rate to " + (income > 0 ? Math.max(0, Math.round((income - spent + top.amount * 0.10) / income * 100)) : 0) + "% of income. Small, repeatable cuts in your top category beat one big sacrifice."
        : "Once you track a few expenses, CashCode will estimate what a small cut in your top category could save.";
    $("ins-avg").textContent = money(data.avgPerDay);
    $("ins-savings").textContent = income > 0 ? data.savingsRate + "%" : "\u2014";
    $("ins-savings-foot").textContent = income > 0 ? money(Math.max(0, income - spent)) + " kept of " + money(income) + " income" : "Set your monthly income to calculate";
    $("ins-split").textContent = spent > 0 ? money(data.needs) + " / " + money(data.wants) : money(0) + " / " + money(0);
    $("ins-flagged").textContent = data.flagged.length;
  }

  function renderReports() {
    var tx = data.transactions, income = data.plan.income, cats = data.categories;
    $("rep-avg").textContent = money(data.avgPerDay);
    $("rep-top").textContent = cats.length ? cats[0].name : "\u2014";
    $("rep-used").textContent = income > 0 && data.spentPct != null ? data.spentPct + "%" : "\u2014";
    $("rep-count").textContent = tx.length;
    $("rep-period").textContent = monthLabel(data.plan.month).toUpperCase();
    if (!cats.length) {
      $("report-bars").innerHTML = '<div class="empty-note" style="margin:auto">No category data yet this month.</div>';
      $("breakdown-list").innerHTML = '<div class="empty-note">Nothing to break down yet.</div>';
      return;
    }
    var max = Math.max.apply(null, cats.map(function (c) { return c.amount; }));
    $("report-bars").innerHTML = cats.map(function (c) {
      return '<div class="report-bar-item"><b>' + moneyShort(c.amount) + '</b><i style="height:' + Math.max(6, c.amount / max * 100) + '%;background:linear-gradient(180deg,' + catOf(c.name).color + ',' + catOf(c.name).color + '88)"></i><span>' + escapeHtml(c.name) + '</span></div>';
    }).join("");
    $("breakdown-list").innerHTML = cats.map(function (c) {
      return '<div class="breakdown-row"><span class="category-color" style="background:' + catOf(c.name).color + '"></span><span>' + escapeHtml(c.name) + ' <small>\u00B7 ' + c.type + '</small></span><small>' + c.pct + '%</small><b>' + money(c.amount) + '</b></div>';
    }).join("");
  }

  /* ---------- Summary export ---------- */
  function buildSummary() {
    var spent = data.spent, income = data.plan.income, cats = data.categories;
    var biggest = data.biggest;
    var lines = [];
    lines.push("CashCode - Monthly Spend Summary");
    lines.push(monthLabel(data.plan.month) + " \u00B7 Currency: " + data.plan.currency);
    lines.push("--------------------------------");
    lines.push("Monthly income:      " + money(income));
    lines.push("Total spent:         " + money(spent) + " (" + data.transactions.length + " expenses)");
    lines.push("Remaining balance:   " + money(data.remaining));
    lines.push("Savings rate:        " + (income > 0 ? data.savingsRate + "% (goal " + data.plan.goal + "%)" : "Not available until income is set"));
    lines.push("Average per day:     " + money(data.avgPerDay));
    if (biggest) lines.push("Biggest expense:     " + biggest.name + " - " + money(biggest.amount) + " (" + biggest.category + ", " + formatDate(biggest.date) + ")");
    lines.push("");
    lines.push("Spending by category:");
    if (cats.length) cats.forEach(function (c) { lines.push("  - " + c.name + ": " + money(c.amount) + " (" + c.pct + "%)"); });
    else lines.push("  (no expenses recorded)");
    return lines.join("\n");
  }
  function downloadFile(name, content, type) {
    var blob = new Blob([content], { type: type || "text/plain;charset=utf-8" });
    var url = URL.createObjectURL(blob);
    var a = document.createElement("a");
    a.href = url; a.download = name;
    document.body.appendChild(a); a.click(); a.remove();
    setTimeout(function () { URL.revokeObjectURL(url); }, 800);
  }
  function copySummary() {
    var text = buildSummary();
    function done() { showToast("Summary copied - paste it anywhere."); }
    function fallback() {
      var ta = document.createElement("textarea");
      ta.value = text; ta.style.position = "fixed"; ta.style.opacity = "0";
      document.body.appendChild(ta); ta.select();
      try { document.execCommand("copy"); done(); } catch (e) { showToast("Copy was blocked - use Download summary instead."); }
      ta.remove();
    }
    if (navigator.clipboard && navigator.clipboard.writeText) { navigator.clipboard.writeText(text).then(done, fallback); }
    else fallback();
  }
  /* CSV is built by the backend; the frontend only downloads it. */
  function downloadCSV() {
    api("/api/export", { method: "POST", body: { month: data.plan.month } }).then(function (j) {
      downloadFile(j.fileName || "cashcode-expenses.csv", j.csv, "text/csv;charset=utf-8");
      showToast("CSV downloaded for " + monthLabel(data.plan.month) + ".");
    }).catch(function (e) { showToast(e.message); });
  }
  function downloadSummary() {
    downloadFile("cashcode-summary-" + data.plan.month + ".txt", buildSummary());
    showToast("Summary downloaded.");
  }
  ["copy-summary-btn", "copy-summary-btn-2"].forEach(function (id) { $(id).addEventListener("click", copySummary); });
  ["download-summary-btn", "download-summary-btn-2"].forEach(function (id) { $(id).addEventListener("click", downloadSummary); });
  ["download-csv-btn", "download-csv-btn-2"].forEach(function (id) { $(id).addEventListener("click", downloadCSV); });

  /* ---------- AI saving advice (backend does the call) ---------- */
  function aiAdvice() {
    var btn = $("ai-advice-btn");
    btn.disabled = true;
    $("quick-tip-title").textContent = "AI saving advice";
    $("quick-tip").textContent = "Asking the AI for tips...";
    api("/api/ai-advice", { method: "POST", body: { month: data.plan.month } }).then(function (j) {
      $("quick-tip").textContent = j.reply;
      if (j.source === "fallback") showToast("AI unavailable - showing rule-based tips.");
      else showToast("AI advice ready (saved to ai_log.txt).");
    }).catch(function (e) { showToast(e.message); $("quick-tip").textContent = "AI advice failed: " + e.message; })
      .finally(function () { btn.disabled = false; });
  }

  /* ---------- Add / edit expense (backend validates and calculates) ---------- */
  var catSelect = $("expense-category");
  catSelect.innerHTML = CATEGORIES.map(function (c) { return '<option value="' + c.name + '">' + c.name + " (" + c.type + ")</option>"; }).join("");
  $("filter-category").innerHTML = '<option value="all">All categories</option>' + CATEGORIES.map(function (c) { return '<option value="' + c.name + '">' + c.name + "</option>"; }).join("");
  function syncTypeField() {
    var category = catOf(catSelect.value);
    $("expense-type-hint").textContent = category.name + " counts as " + category.type + " in the 50/30/20 budget.";
  }
  syncTypeField();
  catSelect.addEventListener("change", syncTypeField);
  $("expense-date").value = todayStr();

  $("expense-form").addEventListener("submit", function (e) {
    e.preventDefault();
    if (!data) { showToast("Backend is not reachable."); return; }
    var payload = {
      amount: $("expense-amount").value,
      name: $("expense-description").value,
      category: catSelect.value,
      date: $("expense-date").value,
      method: $("expense-method").value
    };
    if (editingId !== null) {
      act(api("/api/transactions/" + editingId, { method: "PUT", body: payload }), "Expense updated.").then(function (ok) {
        if (ok !== null) {
          clearEdit();
          e.target.reset();
          $("expense-date").value = todayStr();
          catSelect.value = "Food"; syncTypeField();
          setPage("dashboard");
        }
      });
    } else {
      act(api("/api/transactions", { method: "POST", body: payload })).then(function (d) {
        if (d) {
          e.target.reset();
          $("expense-date").value = todayStr();
          catSelect.value = "Food"; syncTypeField();
          setPage("dashboard");
          var fresh = null;
          d.transactions.forEach(function (t) { if (!fresh || t.id > fresh.id) fresh = t; });
          showToast(fresh && fresh.flagged
            ? "Expense saved - it looks unusually high for " + fresh.category + ", so it was flagged."
            : "Expense saved and dashboard updated.");
        }
      });
    }
  });

  /* ---------- Edit an expense ---------- */
  function startEdit(id) {
    var t = data.transactions.filter(function (x) { return x.id === id; })[0];
    if (!t) return;
    editingId = id;
    $("expense-amount").value = t.amount;
    $("expense-description").value = t.name;
    catSelect.value = t.category; syncTypeField();
    $("expense-date").value = t.date;
    $("expense-method").value = t.method;
    $("cancel-edit").style.display = "";
    $("expense-submit").innerHTML = "Update expense <span>\u2192</span>";
    setPage("add");
    showToast("Editing \"" + t.name + "\" - change anything, then update.");
  }
  function clearEdit() {
    editingId = null;
    $("cancel-edit").style.display = "none";
    $("expense-submit").innerHTML = "Save expense <span>\u2192</span>";
  }
  $("cancel-edit").addEventListener("click", function () {
    clearEdit();
    $("expense-form").reset();
    $("expense-date").value = todayStr();
    catSelect.value = "Food"; syncTypeField();
    showToast("Edit cancelled.");
  });

  /* ---------- Demo data controls ---------- */
  $("reset-demo").addEventListener("click", function () {
    act(api("/api/reset-demo", { method: "POST" }), "Demo month restored.");
    setPage("dashboard");
  });
  $("clear-all").addEventListener("click", function () {
    act(api("/api/clear-all", { method: "POST" }), "All expenses cleared. Add your own to begin.");
    setPage("dashboard");
  });

  /* ---------- Init ---------- */
  fillCurrencySelect($("top-currency"), "MYR");
  fillCurrencySelect($("plan-currency"), "MYR");
  fillCurrencySelect($("settings-currency"), "MYR");
  var apiBanner = document.createElement("div");
  apiBanner.id = "api-banner";
  apiBanner.style.cssText = "display:none;margin:12px 0 0;padding:12px 16px;border:1px solid #5a2b33;background:#2a1a22;color:#ff9d9f;border-radius:10px;font-size:12.5px";
  document.querySelector(".main-shell").prepend(apiBanner);

  /* AI advice button in the dashboard tip panel */
  var aiBtn = document.createElement("button");
  aiBtn.id = "ai-advice-btn";
  aiBtn.type = "button";
  aiBtn.className = "secondary-button small";
  aiBtn.textContent = "\u2726 AI saving advice";
  var stack = document.querySelector(".action-stack");
  if (stack) stack.prepend(aiBtn);
  aiBtn.addEventListener("click", aiAdvice);

  /* ---------- Profile menu (first name + log out) ---------- */
  function setProfile(me) {
    var email = (me && me.email) ? me.email : "";
    profileEmail = email;
    var raw = (me && me.name) ? me.name : (email.split("@")[0] || "user");
    var name = raw.charAt(0).toUpperCase() + raw.slice(1);
    $("profile-name").textContent = name;
    $("profile-avatar").textContent = name.charAt(0).toUpperCase();
    $("top-avatar").textContent = name.charAt(0).toUpperCase();
    var role = (me && me.role) ? me.role : "student";
    $("profile-role").textContent = role.charAt(0).toUpperCase() + role.slice(1).toLowerCase() + " account";
    $("profile-email").textContent = email;
  }
  var profileBtn = $("profile-btn"), profileDrop = $("profile-dropdown");
  function closeProfileDrop() {
    profileDrop.classList.remove("open");
    profileBtn.setAttribute("aria-expanded", "false");
  }
  profileBtn.addEventListener("click", function (e) {
    e.stopPropagation();
    var open = profileDrop.classList.toggle("open");
    profileBtn.setAttribute("aria-expanded", open ? "true" : "false");
  });
  profileBtn.addEventListener("keydown", function (e) {
    if (e.key === "Enter" || e.key === " ") { e.preventDefault(); profileBtn.click(); }
  });
  $("profile-logout").addEventListener("click", logout);
  document.addEventListener("click", function (e) {
    if (!profileDrop.contains(e.target) && !profileBtn.contains(e.target)) closeProfileDrop();
  });

  /* ---------- Init ---------- */
  fillCurrencySelect($("top-currency"), "MYR");
  fillCurrencySelect($("plan-currency"), "MYR");
  fillCurrencySelect($("settings-currency"), "MYR");
  /* default both month fields to the real current month before the backend answers */
  var thisMonth = new Date().toISOString().slice(0, 7);
  $("plan-month").value = thisMonth;
  $("settings-month").value = thisMonth;

  /* Session check: without a valid session, go to the login page */
  if (!token) {
    window.location.href = "/login.html";
  } else {
    api("/api/me").then(function (me) {
      setProfile(me);
      refresh();
    }).catch(function () {
      localStorage.removeItem("cashcode-token");
      window.location.href = "/login.html";
    });
  }
})();
