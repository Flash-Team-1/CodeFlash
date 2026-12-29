/* CodeFlash site: language (EN primary, Fusha Arabic) + light/dark toggle.
   Translatable elements carry data-en / data-ar; the choice is remembered
   locally. Nothing here reads or stores invite tokens. */
(function () {
  "use strict";
  var LANG_KEY = "codeflash-site-lang";
  var THEME_KEY = "codeflash-site-theme";

  function stored(key) {
    try { return window.localStorage.getItem(key); } catch (e) { return null; }
  }
  function store(key, value) {
    try { window.localStorage.setItem(key, value); } catch (e) { /* private mode */ }
  }

  var lang = stored(LANG_KEY) === "ar" ? "ar" : "en";
  var theme = stored(THEME_KEY);
  if (theme === "light" || theme === "dark") {
    document.documentElement.setAttribute("data-theme", theme);
  }

  function applyLang(next) {
    lang = next === "ar" ? "ar" : "en";
    document.documentElement.setAttribute("lang", lang);
    document.documentElement.setAttribute("dir", lang === "ar" ? "rtl" : "ltr");
    var nodes = document.querySelectorAll("[data-en]");
    for (var i = 0; i < nodes.length; i++) {
      var text = nodes[i].getAttribute(lang === "ar" ? "data-ar" : "data-en");
      if (text !== null) nodes[i].textContent = text;
    }
    var btn = document.getElementById("lang-toggle");
    if (btn) btn.textContent = lang === "ar" ? "English" : "العربية";
    store(LANG_KEY, lang);
    document.dispatchEvent(new CustomEvent("codeflash:lang", { detail: { lang: lang } }));
  }

  function isDark() {
    var forced = document.documentElement.getAttribute("data-theme");
    if (forced) return forced === "dark";
    return window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches;
  }

  function applyThemeLabel() {
    var btn = document.getElementById("theme-toggle");
    if (btn) btn.textContent = isDark() ? "☀" : "☾";
  }

  document.addEventListener("DOMContentLoaded", function () {
    applyLang(lang);
    applyThemeLabel();
    var langBtn = document.getElementById("lang-toggle");
    if (langBtn) langBtn.addEventListener("click", function () {
      applyLang(lang === "ar" ? "en" : "ar");
    });
    var themeBtn = document.getElementById("theme-toggle");
    if (themeBtn) themeBtn.addEventListener("click", function () {
      var next = isDark() ? "light" : "dark";
      document.documentElement.setAttribute("data-theme", next);
      store(THEME_KEY, next);
      applyThemeLabel();
    });
  });

  window.CodeFlashSite = {
    lang: function () { return lang; },
    t: function (en, ar) { return lang === "ar" ? ar : en; }
  };
})();
