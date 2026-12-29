document.addEventListener('DOMContentLoaded', function () {
  /* ---------- Theme Toggle (Ivory Light Mode is ALWAYS the default) ---------- */
  var themeToggleBtn = document.getElementById('themeToggle');
  var metaTheme = document.querySelector('meta[name="theme-color"]');
  var savedTheme = null;
  try { savedTheme = localStorage.getItem('blade_theme'); } catch (e) {}

  function applyTheme(theme) {
    if (theme === 'dark') {
      document.documentElement.setAttribute('data-theme', 'dark');
      if (metaTheme) metaTheme.setAttribute('content', '#100F0D');
    } else {
      document.documentElement.removeAttribute('data-theme');
      if (metaTheme) metaTheme.setAttribute('content', '#FAF8F5');
    }
    try { localStorage.setItem('blade_theme', theme === 'dark' ? 'dark' : 'light'); } catch (e) {}
  }

  // Only enter dark mode when the user explicitly chose it previously
  applyTheme(savedTheme === 'dark' ? 'dark' : 'light');

  if (themeToggleBtn) {
    themeToggleBtn.addEventListener('click', function () {
      var isDark = document.documentElement.getAttribute('data-theme') === 'dark';
      applyTheme(isDark ? 'light' : 'dark');
    });
  }

  /* ---------- Mobile Liquid-Glass Drawer ---------- */
  var toggle = document.getElementById('navToggle');
  var drawer = document.getElementById('mobileDrawer');

  function closeNav() {
    if (!drawer || !toggle) return;
    drawer.classList.remove('open');
    toggle.setAttribute('aria-expanded', 'false');
    drawer.setAttribute('aria-hidden', 'true');
  }

  if (toggle && drawer) {
    toggle.addEventListener('click', function (e) {
      e.stopPropagation();
      var open = drawer.classList.toggle('open');
      toggle.setAttribute('aria-expanded', open ? 'true' : 'false');
      drawer.setAttribute('aria-hidden', open ? 'false' : 'true');
    });

    drawer.querySelectorAll('a').forEach(function (a) {
      a.addEventListener('click', closeNav);
    });

    document.addEventListener('click', function (e) {
      if (drawer.classList.contains('open') && !drawer.contains(e.target) && !toggle.contains(e.target)) {
        closeNav();
      }
    });

    document.addEventListener('keydown', function (e) {
      if (e.key === 'Escape') closeNav();
    });
  }

  /* ---------- Copy SHA-256 Buttons ---------- */
  var CHECK_SVG = '<svg class="lucide" viewBox="0 0 24 24" width="14" height="14" aria-hidden="true"><path d="M20 6 9 17l-5-5"/></svg>';
  var COPY_SVG = '<svg class="lucide" viewBox="0 0 24 24" width="14" height="14" aria-hidden="true"><rect width="14" height="14" x="8" y="8" rx="2" ry="2"/><path d="M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2"/></svg>';

  document.querySelectorAll('.copy-sha-btn').forEach(function (btn) {
    btn.addEventListener('click', function () {
      var sha = btn.getAttribute('data-sha') || '';
      if (!sha) return;

      function markCopied() {
        btn.classList.add('copied');
        btn.innerHTML = CHECK_SVG + '<span>Copied</span>';
        window.setTimeout(function () {
          btn.classList.remove('copied');
          btn.innerHTML = COPY_SVG + '<span>Copy</span>';
        }, 1600);
      }

      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(sha).then(markCopied).catch(function () {
          fallbackCopy(sha, markCopied);
        });
      } else {
        fallbackCopy(sha, markCopied);
      }
    });
  });

  function fallbackCopy(text, cb) {
    var ta = document.createElement('textarea');
    ta.value = text;
    ta.style.position = 'fixed';
    ta.style.opacity = '0';
    document.body.appendChild(ta);
    ta.select();
    try { document.execCommand('copy'); } catch (e) {}
    document.body.removeChild(ta);
    cb();
  }

  /* ---------- Interactive Runtime Matcher ---------- */
  var verButtons = document.querySelectorAll('.mc-ver-btn');
  var displayTitle = document.getElementById('matcherTitle');
  var displayJava = document.getElementById('matcherJava');
  var displayRenderer = document.getElementById('matcherRenderer');
  var displayReason = document.getElementById('matcherReason');

  var versionData = {
    '26.4': {
      title: 'Minecraft 26.4+ (26.4.1)',
      java: 'OpenJDK 25 / 26',
      renderer: 'MobileGlues v2.0.1.1 / OpenLTW',
      reason: 'Runs on SDL3 with automatic prefer_opengl configuration, SPIR-V validation bypass (MioLibPatcher v28), and the native ARM Mali S0015 OIT loop patch. Vulkan Zink + Turnip is available as an option on 64-bit Adreno.'
    },
    '1.21.4': {
      title: 'Minecraft 1.21.4',
      java: 'OpenJDK 21',
      renderer: 'OpenLTW / MobileGlues / Zink',
      reason: 'Minecraft 1.20.5 through 1.21.x requires Java 21. OpenLTW and MobileGlues handle ARM Mali and PowerVR reliably, while 64-bit Adreno devices with Vulkan 1.1+ can opt into Vulkan Zink with Turnip.'
    },
    '1.20.4': {
      title: 'Minecraft 1.20.4',
      java: 'OpenJDK 17',
      renderer: 'OpenLTW / NG-GL4ES',
      reason: 'Versions 1.17 through 1.20.4 target Java 17. OpenLTW translates desktop OpenGL over OpenGL ES 3 cleanly, with NG-GL4ES as a lightweight fallback.'
    },
    '1.16.5': {
      title: 'Minecraft 1.16.5',
      java: 'OpenJDK 8 / 11',
      renderer: 'NG-GL4ES',
      reason: 'Legacy Forge and Fabric packs on 1.16.5 pair best with OpenJDK 8 or 11 and NG-GL4ES.'
    },
    '1.12.2': {
      title: 'Minecraft 1.12.2',
      java: 'OpenJDK 8',
      renderer: 'NG-GL4ES',
      reason: 'Classic 1.12.2 modpacks require Java 8. Blade Launcher isolates OpenJDK 8 per profile so newer runtimes never conflict.'
    }
  };

  verButtons.forEach(function (btn) {
    btn.addEventListener('click', function () {
      verButtons.forEach(function (b) {
        b.classList.remove('active');
        b.setAttribute('aria-selected', 'false');
      });
      btn.classList.add('active');
      btn.setAttribute('aria-selected', 'true');
      var data = versionData[btn.getAttribute('data-version')];
      if (data && displayTitle && displayJava && displayRenderer && displayReason) {
        displayTitle.textContent = data.title;
        displayJava.textContent = data.java;
        displayRenderer.textContent = data.renderer;
        displayReason.textContent = data.reason;
      }
    });
  });

  /* ---------- Docs Mobile TOC Auto-Close ---------- */
  var mobileToc = document.querySelector('.docs-toc-mobile');
  if (mobileToc) {
    mobileToc.querySelectorAll('a').forEach(function (a) {
      a.addEventListener('click', function () {
        mobileToc.removeAttribute('open');
      });
    });
  }

  /* ---------- Docs Desktop Scroll-Spy ---------- */
  var tocLinks = document.querySelectorAll('.docs-toc-desktop a[href^="#"]');
  var blocks = document.querySelectorAll('.doc-block[id]');
  if (tocLinks.length && blocks.length && 'IntersectionObserver' in window) {
    var spyIO = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        if (!entry.isIntersecting) return;
        var active = document.querySelector('.docs-toc-desktop a[href="#' + entry.target.id + '"]');
        if (!active) return;
        tocLinks.forEach(function (l) { l.classList.remove('active'); });
        active.classList.add('active');
      });
    }, { rootMargin: '-18% 0px -68% 0px' });
    blocks.forEach(function (b) { spyIO.observe(b); });
  }

  /* ---------- Subtle Editorial Scroll Reveal ---------- */
  var reduced = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  var reveals = document.querySelectorAll('.reveal');
  if (!reveals.length) return;

  if (reduced || !('IntersectionObserver' in window)) {
    reveals.forEach(function (el) { el.classList.add('is-visible'); });
    return;
  }

  var revealIO = new IntersectionObserver(function (entries, obs) {
    entries.forEach(function (entry) {
      if (!entry.isIntersecting) return;
      entry.target.classList.add('is-visible');
      obs.unobserve(entry.target);
    });
  }, { rootMargin: '0px 0px -6% 0px', threshold: 0.05 });

  reveals.forEach(function (el) { revealIO.observe(el); });
});
