(() => {
  document.documentElement.classList.add('has-js');
  const isArabic = document.documentElement.lang.toLowerCase().startsWith('ar');

  // 1. Theme Switcher (Dark Glass & White/Sky-Blue Light Mode)
  const themeBtn = document.getElementById('theme-toggle');
  const metaTheme = document.querySelector('meta[name="theme-color"]');
  const applyTheme = (theme) => {
    document.documentElement.setAttribute('data-theme', theme);
    localStorage.setItem('lamsa-theme', theme);
    if (metaTheme) {
      metaTheme.setAttribute('content', theme === 'light' ? '#FFFFFF' : '#0E0D1A');
    }
    if (themeBtn) {
      themeBtn.setAttribute('aria-label', theme === 'light'
        ? (isArabic ? 'التبديل إلى الوضع الداكن' : 'Switch to dark mode')
        : (isArabic ? 'التبديل إلى الوضع الفاتح' : 'Switch to light mode'));
    }
  };

  const savedTheme = localStorage.getItem('lamsa-theme');
  const prefersLight = window.matchMedia && window.matchMedia('(prefers-color-scheme: light)').matches;
  applyTheme(savedTheme || (prefersLight ? 'light' : 'dark'));

  if (themeBtn) {
    themeBtn.addEventListener('click', () => {
      const current = document.documentElement.getAttribute('data-theme') || 'dark';
      applyTheme(current === 'dark' ? 'light' : 'dark');
    });
  }

  // 2. Mobile Navigation Drawer
  const toggle = document.querySelector('.menu-toggle');
  const nav = document.querySelector('.site-nav');
  if (toggle && nav) {
    const labels = isArabic
      ? { open: 'فتح القائمة', close: 'إغلاق القائمة' }
      : { open: 'Open menu', close: 'Close menu' };
    const setOpen = (open) => {
      toggle.setAttribute('aria-expanded', String(open));
      toggle.setAttribute('aria-label', open ? labels.close : labels.open);
      nav.dataset.open = String(open);
    };
    setOpen(false);
    toggle.addEventListener('click', () => setOpen(toggle.getAttribute('aria-expanded') !== 'true'));
    nav.addEventListener('click', (e) => { if (e.target.closest('a')) setOpen(false); });
    document.addEventListener('keydown', (e) => { if (e.key === 'Escape') setOpen(false); });
  }

  // 3. Interactive Studio Tabs (Plan / Build / Safety / Checkpointing)
  const studioTabs = document.querySelectorAll('.studio-tab');
  const studioPanels = document.querySelectorAll('.studio-panel');
  studioTabs.forEach((tab) => {
    tab.addEventListener('click', () => {
      const target = tab.dataset.tab;
      studioTabs.forEach((t) => t.setAttribute('aria-selected', String(t === tab)));
      studioPanels.forEach((p) => {
        if (p.dataset.panel === target) {
          p.removeAttribute('hidden');
        } else {
          p.setAttribute('hidden', '');
        }
      });
    });
  });

  // 4. Interactive MCP 45+ Connector Filter
  const filterBtns = document.querySelectorAll('.mcp-filter');
  const mcpItems = document.querySelectorAll('.mcp-item');
  filterBtns.forEach((btn) => {
    btn.addEventListener('click', () => {
      const cat = btn.dataset.filter;
      filterBtns.forEach((b) => b.classList.toggle('is-active', b === btn));
      mcpItems.forEach((item) => {
        const cats = (item.dataset.category || '').split(' ');
        if (cat === 'all' || cats.includes(cat)) {
          item.removeAttribute('hidden');
        } else {
          item.setAttribute('hidden', '');
        }
      });
    });
  });
})();