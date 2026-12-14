// GUW Shop staff portal · Purchase Request System (the page that talks to the same Spring Boot process).
// The token lives ONLY in the variable below: not in localStorage, not in the URL, not on the page.
// Signing out drops the variable. All data from the server is written with textContent.
let accessToken = null;
let expiresAt = null;
let expiryTimer = null;

const $ = (id) => document.getElementById(id);
const STEPS = ["DRAFT", "APPROVED", "ORDERED"];
const CHECK = '<svg viewBox="0 0 12 12" aria-hidden="true"><path d="M2 6.5l2.6 2.6L10 3.4" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/></svg>';

const items = new Map();   // requests seen in this browser tab only
let current = null;        // id of the request shown in the detail panel
const activity = [];       // last calls, newest first

function newCorrelationId() {
    return "web-" + crypto.randomUUID().slice(0, 8);
}

function el(tag, attrs = {}, ...children) {
    const node = document.createElement(tag);
    Object.entries(attrs).forEach(([k, v]) => node.setAttribute(k, v));
    children.forEach((c) => node.append(c));
    return node;
}

/** One place for every API call: JSON in, JSON out, X-Correlation-Id always, Bearer when signed in. */
async function call(method, path, body) {
    const correlationId = newCorrelationId();
    const headers = { "X-Correlation-Id": correlationId, "Accept": "application/json" };
    if (body !== undefined) headers["Content-Type"] = "application/json";
    if (accessToken) headers["Authorization"] = "Bearer " + accessToken;

    let response;
    try {
        response = await fetch(path, {
            method,
            headers,
            body: body === undefined ? undefined : JSON.stringify(body),
        });
    } catch {
        const down = { method, path, status: 0, data: { code: "NETWORK", message: "the server did not answer", correlationId }, correlationId };
        record(down);
        return down;
    }
    let data = null;
    try { data = await response.json(); } catch { /* empty body */ }
    const result = { method, path, status: response.status, data, correlationId };
    record(result);
    return result;
}

/** "403 FORBIDDEN: not allowed for your role (correlationId ...)" */
function describe(result) {
    const d = result.data || {};
    if (d.code) return `${result.status} ${d.code}: ${d.message} (correlationId ${d.correlationId || result.correlationId})`;
    return `${result.status}`;
}

// ---------------------------------------------------------------- activity log

function record(result) {
    activity.unshift({ ...result, at: new Date() });
    activity.length = Math.min(activity.length, 8);
    renderLog();
}

function httpBadge(status) {
    const cls = status === 401 || status === 403 ? "s" + status : "s" + String(status)[0];
    return el("span", { class: "http " + cls }, status === 0 ? "ERR" : String(status));
}

function renderLog() {
    const list = $("log");
    list.replaceChildren();
    if (activity.length === 0) {
        list.append(el("li", { class: "muted small" }, "No calls yet."));
        return;
    }
    activity.forEach((r) => {
        const d = r.data || {};
        let detail;
        if (d.code) {
            detail = el("div", { class: "log-detail" }, "code ", el("b", {}, d.code), ", message ", el("b", {}, d.message || ""));
        } else if (d.status) {
            detail = el("div", { class: "log-detail" }, "status ", el("b", {}, d.status), d.businessKey ? ", number " : "", d.businessKey ? el("b", {}, d.businessKey) : "");
        } else if (d.username) {
            detail = el("div", { class: "log-detail" }, "user ", el("b", {}, d.username));
        } else if (d.accessToken === undefined && r.status === 200 && d.expiresIn === undefined) {
            detail = el("div", { class: "log-detail" }, "ok");
        } else {
            detail = el("div", { class: "log-detail" }, "signed in, expiresIn ", el("b", {}, String(d.expiresIn)), " seconds");
        }
        list.append(el("li", {},
            httpBadge(r.status),
            el("div", {}, el("div", { class: "log-call" }, r.method + " " + r.path), detail),
            el("span", { class: "log-cid" }, r.data && r.data.correlationId ? r.data.correlationId : r.correlationId)));
    });
}

// ---------------------------------------------------------------- request detail

function remember(item) {
    items.set(item.id, item);
    current = item.id;
    $("request-id").value = item.id;
    renderDetail();
    renderList();
}

function renderDetail() {
    const item = current && items.get(current);
    $("detail-empty").hidden = !!item;
    $("detail").hidden = !item;
    if (!item) return;

    $("rq-key").textContent = item.businessKey;
    $("rq-title").textContent = item.title;
    $("rq-id").textContent = item.id;
    const status = $("rq-status");
    status.textContent = item.status;
    status.className = "status " + item.status;

    const at = STEPS.indexOf(item.status);
    const pipe = $("pipe");
    pipe.replaceChildren();
    STEPS.forEach((name, i) => {
        const state = at === -1 ? (i === 0 ? "done" : "todo") : i < at ? "done" : i === at ? "current" : "todo";
        const dot = el("span", { class: "dot" });
        dot.innerHTML = CHECK; // constant markup, no server data
        pipe.append(el("li", { class: state }, dot, name.charAt(0) + name.slice(1).toLowerCase()));
    });
    const note = $("pipe-note");
    note.hidden = at !== -1;
    note.textContent = at === -1 ? `This request is ${item.status} and will not move forward.` : "";
}

function renderList() {
    const body = $("list").querySelector("tbody");
    body.replaceChildren();
    $("list-empty").hidden = items.size > 0;
    $("list").hidden = items.size === 0;
    [...items.values()].reverse().forEach((it) => {
        const open = el("button", { type: "button", class: "open" }, "Open");
        open.addEventListener("click", () => { current = it.id; $("request-id").value = it.id; clearNotice(); renderDetail(); renderList(); });
        body.append(el("tr", it.id === current ? { class: "sel" } : {},
            el("td", { class: "num" }, it.businessKey),
            el("td", {}, it.title),
            el("td", {}, el("span", { class: "status " + it.status }, it.status)),
            el("td", {}, open)));
    });
}

// ---------------------------------------------------------------- notices

function show(node, kind, text) {
    node.className = "alert " + kind;
    node.textContent = text;
    node.hidden = false;
}
function clearNotice() { $("notice").hidden = true; }
function flash(kind, text) { show($("flash"), kind, text); }
function clearFlash() { $("flash").hidden = true; }

// ---------------------------------------------------------------- signed in / out

function roleOf(authorities) {
    return (authorities || []).map((a) => a.replace(/^ROLE_/, ""));
}

function signedIn(me) {
    const roles = roleOf(me.authorities);
    const isApprover = roles.includes("APPROVER");
    $("auth").hidden = true;
    $("app").hidden = false;
    $("me-name").textContent = me.username;
    $("me-avatar").textContent = me.username.charAt(0).toUpperCase();
    $("me-role").textContent = roles.join(", ") || "no role";
    $("page-sub").textContent = isApprover
        ? "You can create and read requests, and approve a draft."
        : "You can create and read requests. Approving a draft is for approvers.";
    $("approve-help").textContent = isApprover
        ? "Moves the request from Draft to Approved after the budget check."
        : "Only approvers can approve. You can try it: the server answers 403 and the request stays as it is.";
    $("business-key").value = "PR-" + Math.floor(100 + Math.random() * 900);
    $("title").value = "Winter parkas, 120 pcs, Almaty store";
    clearFlash();
    clearNotice();
    tickExpiry();
    expiryTimer = setInterval(tickExpiry, 1000);
    renderDetail();
    renderList();
    renderLog();
}

function tickExpiry() {
    const left = Math.max(0, Math.round((expiresAt - Date.now()) / 1000));
    const m = Math.floor(left / 60), s = String(left % 60).padStart(2, "0");
    $("me-expires").textContent = `${m}:${s}`;
    $("me-expires").parentElement.classList.toggle("low", left <= 60);
    if (left === 0 && accessToken) logout("Your session expired. Sign in again.");
}

/** Signing out drops the only copy of the token, then makes one call without it so the 401 is visible. */
async function logout(reason) {
    accessToken = null;
    expiresAt = null;
    clearInterval(expiryTimer);
    items.clear();
    current = null;
    activity.length = 0;
    $("app").hidden = true;
    $("auth").hidden = false;
    $("password").value = "";
    $("login-error").hidden = true;
    await anonymousCall(reason || "You are signed out.");
}

async function anonymousCall(prefix) {
    const probe = await call("GET", "/api/v1/purchase-requests/" + crypto.randomUUID());
    show($("signed-out"), "info", `${prefix} Next call without a token: ${describe(probe)}`);
}

// ---------------------------------------------------------------- login

/** Log in with a name and password, then load who the token says we are. */
async function signIn(username, password, welcome) {
    activity.length = 0;   // the activity list starts with this sign-in
    const result = await call("POST", "/api/v1/auth/login", { username, password });
    if (result.status !== 200) {
        accessToken = null; // a failed login stores nothing
        show($("login-error"), "error", describe(result));
        return;
    }
    accessToken = result.data.accessToken;
    expiresAt = Date.now() + result.data.expiresIn * 1000;
    $("password").value = "";

    const me = await call("GET", "/api/me"); // the name and role shown come from the token, via the server
    if (me.status !== 200) { accessToken = null; show($("login-error"), "error", describe(me)); return; }
    signedIn(me.data);
    if (welcome) flash("ok", welcome);
}

$("login-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    $("login-error").hidden = true;
    $("signed-out").hidden = true;
    await signIn($("username").value, $("password").value);
});

// --- registration: a new account is always a requester ---------------------

function showTab(which) {
    const register = which === "register";
    $("login-form").hidden = register;
    $("register-form").hidden = !register;
    $("tab-login").classList.toggle("on", !register);
    $("tab-register").classList.toggle("on", register);
    $("tab-login").setAttribute("aria-selected", String(!register));
    $("tab-register").setAttribute("aria-selected", String(register));
    $("auth-sub").textContent = register
        ? "New accounts are requesters. Approving stays with approvers."
        : "Use your work account to open the request desk.";
    $("login-error").hidden = true;
}
$("tab-login").addEventListener("click", () => showTab("login"));
$("tab-register").addEventListener("click", () => showTab("register"));

$("register-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    $("login-error").hidden = true;
    $("signed-out").hidden = true;
    const username = $("reg-username").value.trim();
    const password = $("reg-password").value;
    if (password !== $("reg-password2").value) {
        show($("login-error"), "error", "The two passwords do not match.");
        return;
    }
    const result = await call("POST", "/api/v1/auth/register", { username, password });
    if (result.status !== 201) {
        show($("login-error"), "error", describe(result));
        return;
    }
    $("reg-password").value = "";
    $("reg-password2").value = "";
    await signIn(username, password, `Account ${username} created. You are signed in as a requester.`);
});

document.querySelectorAll(".demo-user").forEach((b) => b.addEventListener("click", () => {
    showTab("login");
    $("username").value = b.dataset.user;
    $("password").value = b.dataset.pass;
    $("password").focus();
}));

$("try-anon").addEventListener("click", () => { $("login-error").hidden = true; anonymousCall("No token sent."); });
$("logout").addEventListener("click", () => logout("You are signed out."));

// ---------------------------------------------------------------- create, open

$("create-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    clearNotice();
    const result = await call("POST", "/api/v1/purchase-requests", {
        businessKey: $("business-key").value,
        title: $("title").value,
    });
    if (result.status === 201) {
        remember(result.data);
        flash("ok", `Request ${result.data.businessKey} created. It starts as ${result.data.status}.`);
        $("business-key").value = "PR-" + Math.floor(100 + Math.random() * 900);
        return;
    }
    flash("error", describe(result));
});

$("read-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    clearNotice();
    const id = $("request-id").value.trim();
    if (!id) { $("request-id").focus(); return; }
    const result = await call("GET", "/api/v1/purchase-requests/" + encodeURIComponent(id));
    if (result.status === 200) { remember(result.data); clearFlash(); return; }
    flash("error", describe(result));
});

// ---------------------------------------------------------------- the locked action

$("approve").addEventListener("click", async () => {
    const id = current;
    if (!id) return;
    clearFlash();
    const button = $("approve");
    button.disabled = true;
    try {
        const result = await call("POST", "/api/v1/purchase-requests/" + encodeURIComponent(id) + "/approve");
        if (result.status === 200) {
            remember(result.data);
            show($("notice"), "ok", `Approved. The request is now ${result.data.status}.`);
            return;
        }
        if (result.status === 403) {
            // prove the row did not change: read it again (a requester may read)
            const again = await call("GET", "/api/v1/purchase-requests/" + encodeURIComponent(id));
            let still = "";
            if (again.status === 200) { remember(again.data); still = ` The request is unchanged: it is still ${again.data.status}.`; }
            show($("notice"), "error", describe(result) + "." + still);
            return;
        }
        show($("notice"), "error", describe(result));
    } finally {
        button.disabled = false;
    }
});

renderLog();

// ---------------------------------------------------------------- public site <-> staff portal

function showSite() {
    $("site").hidden = false;
    $("auth").hidden = true;
    $("app").hidden = true;
    $("portal-foot").hidden = true;
    window.scrollTo(0, 0);
}
function showPortal() {
    $("site").hidden = true;
    $("portal-foot").hidden = false;
    if (!accessToken) $("auth").hidden = false;
    window.scrollTo(0, 0);
}
$("open-portal").addEventListener("click", showPortal);
$("open-portal-foot").addEventListener("click", showPortal);
$("back-to-shop").addEventListener("click", showSite);
