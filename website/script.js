document.addEventListener('DOMContentLoaded', function () {
  /* ---------- Theme Toggle ---------- */
  var themeToggleBtn = document.getElementById('themeToggle');
  var savedTheme = null;
  try { savedTheme = localStorage.getItem('blade_theme'); } catch (e) {}
  var initialTheme = savedTheme || (window.matchMedia('(prefers-color-scheme: light)').matches ? 'light' : 'dark');

  function applyTheme(theme) {
    document.documentElement.setAttribute('data-theme', theme);
    try { localStorage.setItem('blade_theme', theme); } catch (e) {}
  }
  applyTheme(initialTheme);

  if (themeToggleBtn) {
    themeToggleBtn.addEventListener('click', function () {
      var next = document.documentElement.getAttribute('data-theme') === 'light' ? 'dark' : 'light';
      applyTheme(next);
    });
  }

  /* ---------- Mobile Nav Drawer ---------- */
  var toggle = document.getElementById('navToggle');
  var links = document.getElementById('navLinks');

  function closeNav() {
    if (!links || !toggle) return;
    links.classList.remove('open');
    toggle.setAttribute('aria-expanded', 'false');
  }

  if (toggle && links) {
    toggle.addEventListener('click', function (e) {
      e.stopPropagation();
      var open = links.classList.toggle('open');
      toggle.setAttribute('aria-expanded', open ? 'true' : 'false');
    });
    links.querySelectorAll('a').forEach(function (a) {
      a.addEventListener('click', closeNav);
    });
    document.addEventListener('click', function (e) {
      if (links.classList.contains('open') && !links.contains(e.target) && !toggle.contains(e.target)) {
        closeNav();
      }
    });
    document.addEventListener('keydown', function (e) {
      if (e.key === 'Escape') closeNav();
    });
  }

  /* ---------- Copy SHA-256 Buttons ---------- */
  document.querySelectorAll('.copy-sha-btn').forEach(function (btn) {
    btn.addEventListener('click', function () {
      var sha = btn.getAttribute('data-sha') || '';
      if (!sha) return;
      function markCopied() {
        var orig = btn.textContent;
        btn.textContent = 'Copied!';
        setTimeout(function () { btn.textContent = orig; }, 1600);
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
      title: 'Minecraft 26.4+ (26.4.1 Latest)',
      java: 'OpenJDK 25 LTS / 26',
      renderer: 'MobileGlues v2.0.1.1 / OpenLTW',
      reason: 'Uses SDL3 (26.3+) with automatic prefer_opengl tuning, PipelineValidator.validateSPIRV bypass (MioLibPatcher v28), and the native Mali S0015 OIT loop unroll fix. Vulkan Zink + Turnip is optional on 64-bit Adreno.'
    },
    '1.21.4': {
      title: 'Minecraft 1.21.4 (Modern / Fabric)',
      java: 'OpenJDK 21',
      renderer: 'OpenLTW / MobileGlues v2.0.1.1 / Zink',
      reason: 'Minecraft 1.20.5+ requires Java 21+. OpenLTW and MobileGlues deliver strong compatibility on ARM Mali and PowerVR GPUs, while 64-bit Adreno devices can use Vulkan Zink + Turnip.'
    },
    '1.20.4': {
      title: 'Minecraft 1.20.4 (Trails & Tales)',
      java: 'OpenJDK 17',
      renderer: 'OpenLTW / NG-GL4ES',
      reason: 'Minecraft 1.17 through 1.20.4 runs natively on Java 17. OpenLTW or NG-GL4ES translates desktop OpenGL cleanly to OpenGL ES 3 on mobile GPUs.'
    },
    '1.16.5': {
      title: 'Minecraft 1.16.5 (Nether Update)',
      java: 'OpenJDK 8 / 11',
      renderer: 'NG-GL4ES',
      reason: 'Legacy Java 8 / 11 paired with NG-GL4ES gives the best compatibility for 1.16.5 Forge and Fabric modpacks.'
    },
    '1.12.2': {
      title: 'Minecraft 1.12.2 (Classic Modding)',
      java: 'OpenJDK 8',
      renderer: 'NG-GL4ES',
      reason: 'Classic 1.12.2 modding requires Java 8. Blade Launcher runs isolated OpenJDK 8 runtimes with NG-GL4ES for smooth mobile gameplay.'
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

  /* ---------- Docs Mobile Accordion Auto-Close ---------- */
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
    }, { rootMargin: '-18% 0px -70% 0px' });
    blocks.forEach(function (b) { spyIO.observe(b); });
  }
});
