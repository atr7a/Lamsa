(function(){
  var KEY = "lamsa-theme";
  function applyTheme(t){
    t = t === "light" ? "light" : "dark";
    document.documentElement.setAttribute("data-theme", t);
    var m = document.querySelector('meta[name="theme-color"]');
    if(m) m.setAttribute("content", t === "dark" ? "#080513" : "#F6F4FF");
    document.querySelectorAll("[data-theme-btn]").forEach(function(b){
      var s = b.querySelector(".i-sun"), n = b.querySelector(".i-moon");
      if(s && n){ s.style.display = t === "dark" ? "block" : "none"; n.style.display = t === "light" ? "block" : "none"; }
    });
  }
  function getTheme(){
    try { var v = localStorage.getItem(KEY); if(v === "light" || v === "dark") return v; } catch(e){}
    return window.matchMedia && window.matchMedia("(prefers-color-scheme: light)").matches ? "light" : "dark";
  }
  document.addEventListener("DOMContentLoaded", function(){
    applyTheme(getTheme());
    document.querySelectorAll("[data-theme-btn]").forEach(function(b){
      b.addEventListener("click", function(){
        var next = document.documentElement.getAttribute("data-theme") === "dark" ? "light" : "dark";
        try { localStorage.setItem(KEY, next); } catch(e){}
        applyTheme(next);
      });
    });
    var mt = document.querySelector("[data-menu-btn]"), md = document.querySelector("[data-drawer]");
    if(mt && md){
      mt.addEventListener("click", function(){ md.classList.toggle("open"); });
      md.querySelectorAll("a").forEach(function(a){ a.addEventListener("click", function(){ md.classList.remove("open"); }); });
    }
    document.querySelectorAll("[data-mode-group]").forEach(function(grp){
      var btns = grp.querySelectorAll("button");
      btns.forEach(function(btn){
        btn.addEventListener("click", function(){
          btns.forEach(function(x){ x.classList.remove("active"); });
          btn.classList.add("active");
        });
      });
    });
    document.querySelectorAll("[data-copy]").forEach(function(btn){
      btn.addEventListener("click", function(){
        var txt = btn.getAttribute("data-copy");
        if(navigator.clipboard) navigator.clipboard.writeText(txt);
        var old = btn.textContent;
        btn.textContent = "✓";
        setTimeout(function(){ btn.textContent = old; }, 1400);
      });
    });
    // Interactive language switcher for standalone preview
    var langToggle = document.querySelector("[data-lang-preview]");
    if(langToggle){
      langToggle.addEventListener("click", function(){
        var next = document.documentElement.getAttribute("lang") === "ar" ? "en" : "ar";
        document.documentElement.setAttribute("lang", next);
        document.documentElement.setAttribute("dir", next === "ar" ? "rtl" : "ltr");
        langToggle.textContent = next === "ar" ? "EN" : "عربي";
        document.querySelectorAll("[data-ar][data-en]").forEach(function(el){
          el.textContent = el.getAttribute("data-" + next);
        });
      });
    }
  });
})();
