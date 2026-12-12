(() => {
  const toggle = document.querySelector('.menu-toggle');
  const nav = document.querySelector('.site-nav');
  if (!toggle || !nav) return;

  document.documentElement.classList.add('has-js');
  const isArabic = document.documentElement.lang.toLowerCase().startsWith('ar');
  const labels = isArabic
    ? { open: 'فتح القائمة', close: 'إغلاق القائمة' }
    : { open: 'Open menu', close: 'Close menu' };

  const setOpen = (open) => {
    toggle.setAttribute('aria-expanded', String(open));
    toggle.setAttribute('aria-label', open ? labels.close : labels.open);
    nav.dataset.open = String(open);
  };

  setOpen(false);
  toggle.addEventListener('click', () => {
    setOpen(toggle.getAttribute('aria-expanded') !== 'true');
  });
  nav.addEventListener('click', (event) => {
    if (event.target.closest('a')) setOpen(false);
  });
  document.addEventListener('keydown', (event) => {
    if (event.key === 'Escape') setOpen(false);
  });
})();
