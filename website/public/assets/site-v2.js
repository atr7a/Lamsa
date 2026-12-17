/* Lamsa Agent — Theme Switcher, Stage Preview, Mobile Nav, Docs Search */
(function () {
  var THEME_KEY = "lamsa-theme";

  function applyTheme(theme) {
    var t = theme === "light" ? "light" : "dark";
    document.documentElement.setAttribute("data-theme", t);
    var meta = document.querySelector('meta[name="theme-color"]');
    if (meta) {
      meta.setAttribute("content", t === "dark" ? "#090714" : "#F8F7FF");
    }
    document.querySelectorAll("[data-theme-toggle]").forEach(function (btn) {
      var sun = btn.querySelector(".icon-sun");
      var moon = btn.querySelector(".icon-moon");
      if (sun && moon) {
        sun.style.display = t === "dark" ? "block" : "none";
        moon.style.display = t === "light" ? "block" : "none";
      }
      btn.setAttribute("aria-label", t === "dark" ? "Switch to light theme" : "Switch to dark theme");
      btn.setAttribute("title", t === "dark" ? "Light mode" : "Dark mode");
    });
  }

  function currentTheme() {
    var saved = null;
    try { saved = localStorage.getItem(THEME_KEY); } catch (e) {}
    if (saved === "light" || saved === "dark") return saved;
    return window.matchMedia && window.matchMedia("(prefers-color-scheme: light)").matches ? "light" : "dark";
  }

  document.addEventListener("DOMContentLoaded", function () {
    applyTheme(currentTheme());

    document.querySelectorAll("[data-theme-toggle]").forEach(function (btn) {
      btn.addEventListener("click", function () {
        var next = document.documentElement.getAttribute("data-theme") === "dark" ? "light" : "dark";
        try { localStorage.setItem(THEME_KEY, next); } catch (e) {}
        applyTheme(next);
      });
    });

    // Mobile drawer
    var menuBtn = document.querySelector("[data-menu-toggle]");
    var drawer = document.querySelector("[data-mobile-drawer]");
    if (menuBtn && drawer) {
      menuBtn.addEventListener("click", function () {
        drawer.classList.toggle("open");
      });
      drawer.querySelectorAll("a").forEach(function (a) {
        a.addEventListener("click", function () { drawer.classList.remove("open"); });
      });
    }

    // Hero phone preview tabs
    var stageImg = document.querySelector("[data-stage-img]");
    var stageTabs = document.querySelectorAll("[data-stage-src]");
    if (stageImg && stageTabs.length) {
      stageTabs.forEach(function (tab) {
        tab.addEventListener("click", function () {
          stageTabs.forEach(function (b) { b.classList.remove("active"); });
          tab.classList.add("active");
          stageImg.src = tab.getAttribute("data-stage-src");
          var alt = tab.getAttribute("data-stage-alt");
          if (alt) stageImg.alt = alt;
        });
      });
    }

    // Docs live search
    var docsSearch = document.querySelector("[data-docs-search]");
    if (docsSearch) {
      var sections = document.querySelectorAll(".doc-section");
      var navLinks = document.querySelectorAll(".docs-nav a");
      docsSearch.addEventListener("input", function () {
        var q = docsSearch.value.trim().toLowerCase();
        sections.forEach(function (sec) {
          var match = !q || sec.textContent.toLowerCase().indexOf(q) !== -1;
          sec.style.display = match ? "" : "none";
          var id = sec.getAttribute("id");
          navLinks.forEach(function (link) {
            if (link.getAttribute("href") === "#" + id) {
              link.style.display = match ? "" : "none";
            }
          });
        });
      });
    }

    // Docs language toggle
    var docLangBtn = document.querySelector("[data-doc-lang]");
    if (docLangBtn) {
      docLangBtn.addEventListener("click", function () {
        var cur = document.documentElement.getAttribute("lang") === "ar" ? "en" : "ar";
        document.documentElement.setAttribute("lang", cur);
        document.documentElement.setAttribute("dir", cur === "ar" ? "rtl" : "ltr");
        docLangBtn.textContent = cur === "ar" ? "EN" : "عربي";
        document.querySelectorAll("[data-ar][data-en]").forEach(function (el) {
          el.textContent = el.getAttribute("data-" + cur);
        });
      });
    }
  });
})();
