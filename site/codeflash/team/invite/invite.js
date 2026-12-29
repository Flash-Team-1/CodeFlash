/* CodeFlash team invite landing.
   Token sources, in order: /codeflash/team/invite/{token} path segment,
   then ?token=. The token is never logged, stored, or sent anywhere except
   the preview RPC below and the CodeFlash app deep link the user taps.
   The publishable key is the same public client key shipped in the app
   (app/ide-android/build.gradle.kts); row-level security gates access. */
(function () {
  "use strict";

  var SUPABASE_URL = "https://jbfzbfwrljsmaflkelfv.supabase.co";
  var SUPABASE_PUBLISHABLE_KEY = "sb_publishable_4CWQfEHk2E1-w4jpHK-rnQ_WG4XwBL7";

  function tokenFromLocation() {
    var parts = window.location.pathname.split("/").filter(Boolean);
    var i = parts.lastIndexOf("invite");
    if (i >= 0 && parts[i + 1]) {
      try { return decodeURIComponent(parts[i + 1]); } catch (e) { return parts[i + 1]; }
    }
    var q = new URLSearchParams(window.location.search).get("token");
    return q || "";
  }

  var token = tokenFromLocation();
  var validToken = /^[A-Za-z0-9._~-]{8,512}$/.test(token);
  var isAndroid = /Android/i.test(navigator.userAgent);
  var preview = null;      // RPC result, or null when unavailable
  var previewFailed = false;

  function t(en, ar) {
    return window.CodeFlashSite ? window.CodeFlashSite.t(en, ar) : en;
  }
  function el(id) { return document.getElementById(id); }

  function deepLink(scheme) {
    return scheme + "://team/invite/" + encodeURIComponent(token);
  }
  function intentLink(scheme, pkg) {
    return "intent://team/invite/" + encodeURIComponent(token) +
      "#Intent;scheme=" + scheme + ";package=" + pkg +
      ";S.browser_fallback_url=" + encodeURIComponent(window.location.href) + ";end";
  }

  function wireButtons() {
    var open = el("open-app"), beta = el("open-beta");
    if (!validToken) {
      open.setAttribute("aria-disabled", "true");
      beta.setAttribute("aria-disabled", "true");
      return;
    }
    open.href = isAndroid ? intentLink("codeflash", "org.flash.codeflash")
                          : deepLink("codeflash");
    beta.href = isAndroid ? intentLink("codeflash-beta", "org.flash.codeflash.beta")
                          : deepLink("codeflash-beta");
  }

  var ROLE_LABELS = {
    owner: ["Owner", "مالك"],
    admin: ["Admin", "مشرف"],
    editor: ["Editor", "محرر"],
    viewer: ["Viewer", "مشاهد"]
  };

  var STATUS_TEXT = {
    expired: ["This invite has expired. Ask the team for a new link.",
              "انتهت صلاحية هذه الدعوة. اطلب من الفريق رابطًا جديدًا."],
    exhausted: ["This invite has already been used the maximum number of times. Ask the team for a new link.",
                "استُخدمت هذه الدعوة بالفعل أقصى عدد من المرات. اطلب من الفريق رابطًا جديدًا."],
    revoked: ["This invite was revoked by the team. Ask them for a new link if you still need access.",
              "ألغى الفريق هذه الدعوة. اطلب رابطًا جديدًا إذا كنت ما تزال بحاجة إلى الوصول."],
    rate_limited: ["Too many attempts right now. Wait a moment, then open the link again.",
                   "محاولات كثيرة الآن. انتظر قليلًا ثم افتح الرابط مجددًا."],
    invalid: ["This invite link is not valid. Check that you opened the full link, or ask the team for a new one.",
              "رابط الدعوة هذا غير صالح. تأكد من فتح الرابط كاملًا، أو اطلب من الفريق رابطًا جديدًا."],
    disabled: ["Team invites are not available right now. Try again later, or ask the team admin.",
               "دعوات الفريق غير متاحة حاليًا. حاول لاحقًا أو اسأل مشرف الفريق."]
  };

  function statusOf(p) {
    if (!validToken) return "invalid";
    if (!p) return previewFailed ? "unknown" : "loading";
    if (p.flagEnabled === false) return "disabled";
    var s = String(p.status || "").toLowerCase();
    if (s === "ok" || s === "valid" || s === "active" || s === "pending") return "ok";
    if (STATUS_TEXT[s]) return s;
    return s || "unknown";
  }

  function render() {
    var loading = el("loading"), box = el("preview");
    var status = statusOf(preview);
    if (status === "loading") { loading.hidden = false; box.hidden = true; return; }
    loading.hidden = true; box.hidden = false;

    var p = preview || {};
    var name = p.teamName || t("You are invited to a CodeFlash team",
                               "أنت مدعو إلى فريق في CodeFlash");
    el("team-name").textContent = name;

    var avatar = el("team-avatar");
    avatar.textContent = "";
    if (p.teamPhotoUrl && /^https:\/\//.test(p.teamPhotoUrl)) {
      var img = document.createElement("img");
      img.src = p.teamPhotoUrl;
      img.alt = "";
      img.referrerPolicy = "no-referrer";
      img.onerror = function () { avatar.textContent = name.charAt(0).toUpperCase(); };
      avatar.appendChild(img);
    } else {
      avatar.textContent = name.charAt(0).toUpperCase();
    }

    var pill = el("status-pill");
    if (status === "ok") {
      pill.hidden = false;
      pill.textContent = t("Team invite", "دعوة فريق");
    } else {
      pill.hidden = true;
    }

    var lines = [];
    if (p.inviterLabel) {
      lines.push(t("Invited by ", "دعاك ") + p.inviterLabel);
    }
    var role = ROLE_LABELS[String(p.role || "").toLowerCase()];
    if (role) lines.push(t("You would join as: ", "ستنضم بصفة: ") + t(role[0], role[1]));
    if (p.expiresAt) {
      var when = new Date(p.expiresAt);
      if (!isNaN(when.getTime())) {
        var lang = window.CodeFlashSite && window.CodeFlashSite.lang() === "ar" ? "ar" : "en";
        lines.push(t("Invite expires: ", "تنتهي الدعوة في: ") +
          when.toLocaleString(lang, { dateStyle: "medium", timeStyle: "short" }));
      }
    }
    if (!lines.length && status === "ok") {
      lines.push(t("Open CodeFlash to review and accept this invite.",
                   "افتح CodeFlash لمراجعة هذه الدعوة وقبولها."));
    }
    el("invite-meta").textContent = lines.join(" · ");

    var note = el("status-note");
    if (status !== "ok" && status !== "unknown" && STATUS_TEXT[status]) {
      note.hidden = false;
      note.textContent = t(STATUS_TEXT[status][0], STATUS_TEXT[status][1]);
    } else if (status === "unknown") {
      note.hidden = false;
      note.textContent = t(
        "We could not load the invite details. You can still open it in CodeFlash.",
        "تعذّر تحميل تفاصيل الدعوة. ما يزال بإمكانك فتحها في CodeFlash.");
    } else {
      note.hidden = true;
    }

    var joinable = status === "ok" || status === "unknown";
    el("open-app").setAttribute("aria-disabled", joinable && validToken ? "false" : "true");
    el("open-beta").setAttribute("aria-disabled", joinable && validToken ? "false" : "true");
  }

  function fetchPreview() {
    if (!validToken) { previewFailed = true; render(); return; }
    fetch(SUPABASE_URL + "/rest/v1/rpc/team_invite_preview", {
      method: "POST",
      referrerPolicy: "no-referrer",
      headers: {
        "apikey": SUPABASE_PUBLISHABLE_KEY,
        "Authorization": "Bearer " + SUPABASE_PUBLISHABLE_KEY,
        "Content-Type": "application/json"
      },
      body: JSON.stringify({ p_token: token })
    }).then(function (res) {
      if (!res.ok) throw new Error("preview unavailable");
      return res.json();
    }).then(function (data) {
      preview = Array.isArray(data) ? (data[0] || {}) : (data || {});
      render();
    }).catch(function () {
      /* RPC not live yet or network error: generic card, deep link still works. */
      previewFailed = true;
      render();
    });
  }

  function autoOpenOnAndroid() {
    if (!isAndroid || !validToken) return;
    /* One gentle attempt; if the app is missing the browser stays here and
       the preview card (already rendering) is the fallback. */
    var left = false;
    function onHide() { left = true; }
    document.addEventListener("visibilitychange", function () {
      if (document.hidden) onHide();
    }, { once: true });
    window.setTimeout(function () {
      if (!left && !document.hidden) render();
    }, 1600);
    window.location.href = intentLink("codeflash", "org.flash.codeflash");
  }

  document.addEventListener("DOMContentLoaded", function () {
    wireButtons();
    render();
    fetchPreview();
    autoOpenOnAndroid();
  });
  document.addEventListener("codeflash:lang", render);
})();
