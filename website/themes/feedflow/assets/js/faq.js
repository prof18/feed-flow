/* FAQ: search filter + keyboard accessibility */
(function () {
  const searchInput = document.querySelector('.faq-search');
  if (!searchInput) return;

  /* Show the search input (hidden by default for no-JS) */
  const wrap = document.querySelector('.faq-search-wrap');
  if (wrap) wrap.hidden = false;

  const items = Array.from(document.querySelectorAll('.faq-item-page'));

  searchInput.addEventListener('input', () => {
    const q = searchInput.value.trim().toLowerCase();

    items.forEach((item) => {
      const title = item.querySelector('summary')?.textContent?.toLowerCase() || '';
      const body  = item.querySelector('.faq-answer-page')?.textContent?.toLowerCase() || '';
      const match = !q || title.includes(q) || body.includes(q);
      item.hidden = !match;
      if (match && q) item.open = true;
    });
  });
})();

/* Press kit: copy-to-clipboard buttons */
(function () {
  document.querySelectorAll('.copy-btn').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const target = btn.dataset.copy
        ? document.querySelector(btn.dataset.copy)
        : btn.closest('.boilerplate-block, .quote-card');

      if (!target) return;

      const text = target.querySelector('p')?.textContent?.trim()
        || target.textContent?.trim()
        || '';

      try {
        await navigator.clipboard.writeText(text);
        const orig = btn.textContent;
        btn.textContent = 'Copied!';
        setTimeout(() => { btn.textContent = orig; }, 1800);
      } catch {
        /* clipboard API not available */
      }
    });
  });
})();

/* Scroll reveal */
(function () {
  const els = document.querySelectorAll('.reveal');
  if (!els.length) return;
  if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
    els.forEach(el => el.classList.add('visible'));
    return;
  }
  const io = new IntersectionObserver((entries) => {
    entries.forEach(entry => {
      if (entry.isIntersecting) {
        entry.target.classList.add('visible');
        io.unobserve(entry.target);
      }
    });
  }, { threshold: 0.08 });

  els.forEach(el => io.observe(el));
})();

/* FAQ: support email, assembled on click so the address isn't in the page source */
(function () {
  document.querySelectorAll('.js-support-email').forEach((link) => {
    link.hidden = false;
    link.addEventListener('click', (event) => {
      event.preventDefault();
      const address = atob(link.dataset.e);
      const subject = encodeURIComponent('FeedFlow question');
      const body = encodeURIComponent(
        'Describe your question or problem. Please include your platform (Android, iPhone, iPad, Mac, Windows or Linux), the app version and, if it\'s about a feed, its link.\n\n'
      );
      window.location.href = 'mailto:' + address + '?subject=' + subject + '&body=' + body;
    });
  });
})();

/* FAQ: copy a question's link, and open the question a #hash points to */
(function () {
  document.querySelectorAll('.js-faq-copy-link').forEach((link) => {
    const label = link.querySelector('.faq-copy-link-label');
    const original = label.textContent;
    let timer;
    link.addEventListener('click', async (event) => {
      if (!navigator.clipboard) return; /* fall back to opening the question's page */
      event.preventDefault();
      try {
        await navigator.clipboard.writeText(link.dataset.url);
        label.textContent = 'Link copied';
        link.classList.add('is-copied');
        clearTimeout(timer);
        timer = setTimeout(() => {
          label.textContent = original;
          link.classList.remove('is-copied');
        }, 2000);
      } catch {
        window.location.href = link.dataset.url;
      }
    });
  });

  const openFromHash = () => {
    const id = decodeURIComponent(window.location.hash.slice(1));
    const item = id && document.getElementById(id);
    if (item && item.matches('.faq-item-page')) {
      item.open = true;
      item.scrollIntoView({ block: 'start' });
    }
  };
  openFromHash();
  window.addEventListener('hashchange', openFromHash);
})();
