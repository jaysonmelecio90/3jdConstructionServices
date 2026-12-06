/* ============================================================
   getapp.js — "Get the app" page (signed-in users only)
   Shows the latest Android app published with tools/publish-apk.ps1
   and lets the user download it. Data from api/v1/app.php?action=latest.
   ============================================================ */
(function (w) {
  "use strict";
  var S = w.Shell;

  document.addEventListener("DOMContentLoaded", init);

  async function init() {
    var m = await S.mount("getapp", { title: "Get the app" });
    if (!m) return;
    var root = m.content;

    root.appendChild(S.el("div", { class: "mb-3" }, [
      S.el("h2", { class: "h4 fw-bold mb-0", text: "Get the Android app" }),
      S.el("p", { class: "text-secondary small mb-0",
        text: "The 3J & D Construction app keeps the company records on your phone, so they open even without internet." }),
    ]));

    var body = S.el("div");
    root.appendChild(body);
    body.innerHTML = '<div class="text-center text-secondary py-5"><div class="spinner-border text-warning"></div></div>';

    var latest = null;
    try {
      latest = await S.api("GET", "api/v1/app.php?action=latest");
    } catch (err) {
      S.emptyState(body, (err && err.message) || "Could not check the app version.", "phone");
      return;
    }
    render(body, latest);
  }

  function mb(bytes) {
    return (Number(bytes || 0) / 1048576).toFixed(1) + " MB";
  }

  function render(body, a) {
    S.clear(body);
    var row = S.el("div", { class: "row g-3" });
    body.appendChild(row);

    // Download card.
    var notes = a.notes ? S.el("p", { class: "small mb-3", style: "white-space:pre-line", text: a.notes }) : null;
    row.appendChild(S.el("div", { class: "col-lg-6" }, S.el("div", { class: "card h-100" }, S.el("div", { class: "card-body" }, [
      S.el("div", { class: "d-flex align-items-center gap-3 mb-3" }, [
        S.el("span", {
          class: "d-grid rounded-3", style: "width:56px;height:56px;place-items:center;background:var(--brand);color:#fff",
          html: '<svg viewBox="0 0 24 24" width="30" height="30" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M5 18h14"/><path d="M7 18V8l5-3v13"/><path d="M17 18v-7l-5-3"/></svg>',
        }),
        S.el("div", null, [
          S.el("div", { class: "fw-bold fs-5", text: "3J&D Construction" }),
          S.el("div", { class: "text-secondary small", text: "Version " + a.version_name + " · " + mb(a.size) + " · Android 8.0 or newer" }),
        ]),
      ]),
      notes,
      S.el("a", { class: "btn btn-primary btn-lg w-100", href: a.download || "api/v1/app.php?action=download" }, [
        S.el("i", { class: "bi bi-download me-2" }), "Download APK",
      ]),
      S.el("div", { class: "text-secondary small mt-2", text: "Published " + (w.fmtDate ? w.fmtDate(String(a.uploaded_at).slice(0, 10), String(a.uploaded_at).slice(0, 10)) : a.uploaded_at) }),
      S.el("details", { class: "small mt-3" }, [
        S.el("summary", { class: "text-secondary", text: "File fingerprint (SHA-256)" }),
        S.el("code", { class: "d-block mt-1 text-break", text: a.sha256 }),
      ]),
    ]))));

    // Install steps.
    var steps = [
      "Open this page on your Android phone and tap Download APK.",
      "Open the downloaded file. If Android asks, allow your browser to install apps (Install unknown apps).",
      "Tap Install, then open 3J&D Construction.",
      "Sign in with the same email and password you use on this website.",
      "Optional: in the app's Settings, turn on fingerprint / face unlock.",
    ];
    row.appendChild(S.el("div", { class: "col-lg-6" }, S.el("div", { class: "card h-100" }, S.el("div", { class: "card-body" }, [
      S.el("h3", { class: "h6 fw-bold mb-3", text: "How to install" }),
      S.el("ol", { class: "small ps-3 mb-3" }, steps.map(function (s) { return S.el("li", { class: "mb-2", text: s }); })),
      S.el("div", { class: "alert alert-secondary small mb-0" }, [
        S.el("i", { class: "bi bi-arrow-repeat me-1" }),
        "After the first install, the app tells you when a new version is ready and updates itself. Your data on the phone stays.",
      ]),
    ]))));
  }
})(window);
