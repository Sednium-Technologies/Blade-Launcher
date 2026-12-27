document.documentElement.classList.add('js');

document.addEventListener('DOMContentLoaded', function () {

  /* ---------- Theme Toggle (Dark / Light) ---------- */
  var themeToggleBtn = document.getElementById('themeToggle');
  var currentTheme = localStorage.getItem('blade_theme') || 
    (window.matchMedia('(prefers-color-scheme: light)').matches ? 'light' : 'dark');

  function applyTheme(theme) {
    document.documentElement.setAttribute('data-theme', theme);
    localStorage.setItem('blade_theme', theme);
  }

  applyTheme(currentTheme);

  if (themeToggleBtn) {
    themeToggleBtn.addEventListener('click', function () {
      var newTheme = document.documentElement.getAttribute('data-theme') === 'light' ? 'dark' : 'light';
      applyTheme(newTheme);
    });
  }

  /* ---------- Mobile Nav Toggle ---------- */
  var toggle = document.getElementById('navToggle');
  var links = document.getElementById('navLinks');
  if (toggle && links) {
    toggle.addEventListener('click', function () {
      var open = links.classList.toggle('open');
      toggle.setAttribute('aria-expanded', open ? 'true' : 'false');
    });
    links.querySelectorAll('a').forEach(function (a) {
      a.addEventListener('click', function () {
        links.classList.remove('open');
        toggle.setAttribute('aria-expanded', 'false');
      });
    });
  }

  var reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  /* ---------- Scroll Reveal Animations ---------- */
  var revealTargets = document.querySelectorAll(
    '.hero-copy, .hero-device, .strip-item, .feature, .doc-block, .cl-entry, .download-inner > *, .compare-table-wrapper, .matcher-container, .screenshot-card, .faq-card, .specs-table-wrapper'
  );
  revealTargets.forEach(function (el) { el.classList.add('reveal'); });

  if (reduceMotion || !('IntersectionObserver' in window)) {
    revealTargets.forEach(function (el) { el.classList.add('in'); });
  } else {
    var io = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        if (entry.isIntersecting) {
          entry.target.classList.add('in');
          io.unobserve(entry.target);
        }
      });
    }, { threshold: 0.12, rootMargin: '0px 0px -40px 0px' });
    revealTargets.forEach(function (el) { io.observe(el); });

    // Stagger feature cards
    document.querySelectorAll('.feature-grid').forEach(function (grid) {
      Array.from(grid.children).forEach(function (el, i) {
        el.style.transitionDelay = (i % 3) * 80 + 'ms';
      });
    });
  }

  /* ---------- Count-Up Numbers ---------- */
  var counters = document.querySelectorAll('.strip-num[data-count]');
  if (counters.length && !reduceMotion && 'IntersectionObserver' in window) {
    var countIO = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        if (!entry.isIntersecting) return;
        var el = entry.target;
        var target = parseInt(el.getAttribute('data-count'), 10);
        var start = performance.now();
        var dur = 850;
        function tick(now) {
          var p = Math.min((now - start) / dur, 1);
          var eased = 1 - Math.pow(1 - p, 3);
          el.textContent = Math.round(eased * target);
          if (p < 1) requestAnimationFrame(tick);
          else el.textContent = target;
        }
        requestAnimationFrame(tick);
        countIO.unobserve(el);
      });
    }, { threshold: 0.5 });
    counters.forEach(function (el) { countIO.observe(el); });
  }

  /* ---------- Interactive Minecraft Runtime & Renderer Matcher ---------- */
  var verButtons = document.querySelectorAll('.mc-ver-btn');
  var displayTitle = document.getElementById('matcherTitle');
  var displayJava = document.getElementById('matcherJava');
  var displayRenderer = document.getElementById('matcherRenderer');
  var displayReason = document.getElementById('matcherReason');

  var versionData = {
    '26.4': {
      title: 'Minecraft 26.4+ (26.4.1 Latest)',
      java: 'OpenJDK 25 LTS / 26 JRE',
      renderer: 'MobileGlues v2.0.1.1 / OpenLTW',
      reason: 'Uses SDL3 (26.3+) with automatic prefer_opengl configuration, PipelineValidator.validateSPIRV compatibility patch (MioLibPatcher v28), and native Mali S0015 OIT shader fix. Vulkan Zink + Turnip is available optionally on 64-bit Adreno.'
    },
    '1.21.4': {
      title: 'Minecraft 1.21.4 (Modern / Fabric)',
      java: 'OpenJDK 21 JRE',
      renderer: 'OpenLTW / MobileGlues v2.0.1.1 / Zink',
      reason: 'Minecraft 1.20.5+ requires Java 21+. OpenLTW and MobileGlues provide high compatibility on ARM Mali and PowerVR GPUs, while 64-bit Adreno devices can run Vulkan Zink + Turnip.'
    },
    '1.20.4': {
      title: 'Minecraft 1.20.4 (Trails & Tales)',
      java: 'OpenJDK 17 JRE',
      renderer: 'OpenLTW / NG-GL4ES',
      reason: 'Minecraft 1.17 through 1.20.4 runs natively on Java 17. OpenLTW or NG-GL4ES translates desktop OpenGL cleanly to OpenGL ES 3 on mobile GPUs.'
    },
    '1.16.5': {
      title: 'Minecraft 1.16.5 (Nether Update)',
      java: 'OpenJDK 8 / 11 JRE',
      renderer: 'NG-GL4ES',
      reason: 'Legacy Java 8 / 11 with NG-GL4ES provides optimal compatibility for 1.16.5 Forge and Fabric modpacks.'
    },
    '1.12.2': {
      title: 'Minecraft 1.12.2 (Classic Modding)',
      java: 'OpenJDK 8 JRE',
      renderer: 'NG-GL4ES',
      reason: 'Classic 1.12.2 modding requires Java 8. Blade Launcher boots isolated OpenJDK 8 runtimes with NG-GL4ES for smooth 60 FPS mobile gameplay.'
    }
  };

  verButtons.forEach(function (btn) {
    btn.addEventListener('click', function () {
      verButtons.forEach(function (b) { b.classList.remove('active'); });
      btn.classList.add('active');
      var verKey = btn.getAttribute('data-version');
      var data = versionData[verKey];
      if (data && displayTitle && displayJava && displayRenderer && displayReason) {
        displayTitle.textContent = data.title;
        displayJava.textContent = data.java;
        displayRenderer.textContent = data.renderer;
        displayReason.textContent = data.reason;
      }
    });
  });

  /* ---------- Interactive Device 3D Tilt Effect ---------- */
  var deviceEl = document.querySelector('.hero-device .device');
  if (deviceEl && !reduceMotion) {
    var heroEl = document.querySelector('.hero');
    heroEl.addEventListener('mousemove', function (e) {
      var rect = deviceEl.getBoundingClientRect();
      var x = e.clientX - (rect.left + rect.width / 2);
      var y = e.clientY - (rect.top + rect.height / 2);
      var maxTilt = 12;
      var tiltX = -(y / (window.innerHeight / 2)) * maxTilt;
      var tiltY = (x / (window.innerWidth / 2)) * maxTilt;
      deviceEl.style.transform = 'perspective(1000px) rotateX(' + tiltX.toFixed(2) + 'deg) rotateY(' + tiltY.toFixed(2) + 'deg) translateY(-4px)';
    });

    heroEl.addEventListener('mouseleave', function () {
      deviceEl.style.transform = 'perspective(1000px) rotateX(0deg) rotateY(0deg) translateY(0px)';
    });
  }

  /* ---------- Docs Scroll-Spy ---------- */
  var tocLinks = document.querySelectorAll('.docs-toc a[href^="#"]');
  var blocks = document.querySelectorAll('.doc-block[id]');
  if (tocLinks.length && blocks.length && 'IntersectionObserver' in window) {
    var spyIO = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        var link = document.querySelector('.docs-toc a[href="#' + entry.target.id + '"]');
        if (!link) return;
        if (entry.isIntersecting) {
          tocLinks.forEach(function (l) { l.classList.remove('active'); });
          link.classList.add('active');
        }
      });
    }, { rootMargin: '-20% 0px -70% 0px' });
    blocks.forEach(function (b) { spyIO.observe(b); });
  }

});
