(function(){
  var KEY = "lamsa-theme";
  var FB_KEY = "lamsa-feedback-seen-v1";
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
  function showToast(msg){
    var el = document.querySelector(".lamsa-toast");
    if(!el){
      el = document.createElement("div");
      el.className = "lamsa-toast";
      el.setAttribute("role", "status");
      el.setAttribute("aria-live", "polite");
      document.body.appendChild(el);
    }
    el.textContent = msg;
    el.classList.add("show");
    clearTimeout(el._t);
    el._t = setTimeout(function(){ el.classList.remove("show"); }, 1800);
  }
  function copyText(txt, cb){
    if(navigator.clipboard && navigator.clipboard.writeText){
      navigator.clipboard.writeText(txt).then(cb).catch(function(){ fallbackCopy(txt, cb); });
    } else {
      fallbackCopy(txt, cb);
    }
  }
  function fallbackCopy(txt, cb){
    try {
      var ta = document.createElement("textarea");
      ta.value = txt;
      ta.style.position = "fixed";
      ta.style.opacity = "0";
      document.body.appendChild(ta);
      ta.select();
      document.execCommand("copy");
      document.body.removeChild(ta);
    } catch(e){}
    cb();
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
        var isAr = document.documentElement.getAttribute("lang") === "ar";
        var labelEl = btn.querySelector("[data-copy-label]") || btn;
        var old = labelEl.textContent;
        copyText(txt, function(){
          labelEl.textContent = isAr ? "تم النسخ" : "Copied";
          showToast(isAr ? ("تم نسخ: " + txt) : ("Copied: " + txt));
          setTimeout(function(){ labelEl.textContent = old; }, 1600);
        });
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
    // One-time sleek Feedback Widget
    var fbCard = document.getElementById("lamsa-fb-card");
    var fbFab = document.getElementById("lamsa-fb-fab");
    var fbClose = document.getElementById("lamsa-fb-close");
    var fbSend = document.getElementById("lamsa-fb-send");
    var fbInput = document.getElementById("lamsa-fb-input");
    if(fbCard && fbFab){
      var selectedRate = "";
      var markSeen = function(){ try { localStorage.setItem(FB_KEY, "1"); } catch(e){} };
      var openFb = function(){ fbCard.classList.add("open"); };
      var closeFb = function(){ fbCard.classList.remove("open"); markSeen(); };
      fbFab.addEventListener("click", function(){
        if(fbCard.classList.contains("open")) closeFb(); else openFb();
      });
      if(fbClose) fbClose.addEventListener("click", closeFb);
      fbCard.querySelectorAll(".lamsa-fb-rate").forEach(function(b){
        b.addEventListener("click", function(){
          fbCard.querySelectorAll(".lamsa-fb-rate").forEach(function(x){ x.classList.remove("active"); });
          b.classList.add("active");
          selectedRate = b.getAttribute("data-rate") || "";
        });
      });
      if(fbSend){
        fbSend.addEventListener("click", function(){
          var isAr = document.documentElement.getAttribute("lang") === "ar";
          var note = fbInput ? fbInput.value.trim() : "";
          var subject = encodeURIComponent("[Lamsa Website Feedback] " + (selectedRate || "General"));
          var body = encodeURIComponent("Rating: " + (selectedRate || "Not selected") + "\nPage: " + location.href + "\n\n" + note);
          markSeen();
          fbCard.classList.remove("open");
          showToast(isAr ? "شكراً لملاحظتك" : "Thank you for your feedback");
          window.location.href = "mailto:support@lamsa-agent.cv?subject=" + subject + "&body=" + body;
        });
      }
      var seen = false;
      try { seen = localStorage.getItem(FB_KEY) === "1"; } catch(e){}
      if(!seen){
        setTimeout(function(){
          try { if(localStorage.getItem(FB_KEY) !== "1") openFb(); } catch(e){}
        }, 6000);
      }
    }
  });
})();

(function(){
  function closeMore(except){document.querySelectorAll(".nav-more[open]").forEach(function(d){if(d!==except)d.removeAttribute("open");});}
  function drawerEls(){return {btn:document.querySelector("[data-menu-btn]"),dr:document.querySelector("[data-drawer]")};}
  function closeDrawer(){var x=drawerEls();if(x.btn&&x.dr&&x.dr.classList.contains("open")){x.dr.classList.remove("open");x.btn.setAttribute("aria-expanded","false");}}
  document.addEventListener("click",function(e){
    var t=e.target;if(!t||!t.closest)return;
    closeMore(t.closest(".nav-more"));
    if(!t.closest("[data-drawer]")&&!t.closest("[data-menu-btn]"))closeDrawer();
  });
  document.addEventListener("keydown",function(e){if(e.key==="Escape"){closeMore(null);closeDrawer();}});
  document.addEventListener("DOMContentLoaded",function(){
    var x=drawerEls();if(!x.btn||!x.dr)return;
    x.btn.addEventListener("click",function(){setTimeout(function(){x.btn.setAttribute("aria-expanded",x.dr.classList.contains("open")?"true":"false");},0);});
    x.dr.querySelectorAll(".drawer-group").forEach(function(g){if(g.querySelector('[aria-current="page"]'))g.setAttribute("open","");});
  });
})();

// Privacy-friendly, cookieless Vercel Web Analytics
(function(){
  if(location.protocol === "file:" || document.querySelector('script[src="/_vercel/insights/script.js"]')) return;
  window.va = window.va || function(){ (window.vaq = window.vaq || []).push(arguments); };
  var s = document.createElement("script");
  s.defer = true;
  s.src = "/_vercel/insights/script.js";
  document.head.appendChild(s);
})();
