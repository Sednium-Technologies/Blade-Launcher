/* =====================================================================
   Blade Launcher — Animated Technoblade Pig + Gold Crown ASCII Renderer
   Pure Canvas2D renderer (DPR-sharp, 60fps, zero layout shift).
   Quarantined monospace canvas honoring Technoblade's crowned pig emblem.
   ===================================================================== */
(function () {
  'use strict';

  var canvas = document.getElementById('technoAscii');
  if (!canvas) return;
  var ctx = canvas.getContext('2d');
  if (!ctx) return;

  // 8x8 pixel-accurate Technoblade pig-with-gold-crown map matching website/img/icon.webp
  // Key:
  //  GB = Crown bright gold tip      GM = Crown warm gold band     GD = Crown shaded base
  //  JS = Sapphire jewel             JR = Crimson ruby jewel       JE = Emerald jewel
  //  PF = Forehead blush pink        PB = Base pastel pink         PS = Soft pink shade
  //  SL = Snout light highlight      SM = Snout mid pink           SB = Snout bottom shade
  //  SN = Snout nostril              EI = Eye charcoal pupil       EW = Eye ivory sclera
  var PIXELS = [
    ['GM', 'PF', 'GB', 'PF', 'PF', 'GB', 'PF', 'GB'],
    ['GM', 'GM', 'JS', 'GM', 'JR', 'GM', 'JE', 'GM'],
    ['GD', 'GD', 'GD', 'GD', 'GD', 'GD', 'GD', 'GD'],
    ['EI', 'EW', 'PB', 'PB', 'PB', 'PB', 'EW', 'EI'],
    ['PB', 'PB', 'SL', 'SL', 'SL', 'SL', 'PB', 'PB'],
    ['PB', 'PB', 'SN', 'SM', 'SM', 'SN', 'PB', 'PB'],
    ['PB', 'PS', 'SB', 'SB', 'SB', 'SB', 'PB', 'PB'],
    ['PS', 'PB', 'PB', 'PB', 'PB', 'PB', 'PB', 'PS'],
  ];

  // Editorial color palettes tuned for Ivory Light (default) and optional Dark Mode
  var PALETTES = {
    light: {
      GB: [212, 152, 22],   // warm metallic champagne gold tip
      GM: [188, 128, 18],   // rich antique gold band
      GD: [148, 96, 12],    // deep gold shadow base
      SWEEP: [255, 226, 120], // specular crown glint peak
      JS: [49, 98, 168],    // muted sapphire jewel
      JR: [176, 48, 66],    // editorial crimson ruby
      JE: [44, 134, 88],    // warm emerald jewel
      PF: [222, 146, 150],  // forehead blush rose
      PB: [230, 158, 162],  // signature pastel-pink face
      PS: [212, 134, 139],  // soft dusty-pink shade
      SL: [238, 184, 186],  // snout soft rose highlight
      SM: [218, 142, 146],  // snout center blush
      SB: [194, 118, 124],  // snout lower shadow
      SN: [118, 64, 68],    // dusty cocoa-rose nostril
      EI: [34, 30, 28],     // warm charcoal ink pupil
      EW: [236, 232, 224],  // soft pearl sclera (distinct on Ivory)
      EW_OUT: [176, 166, 156], // subtle eye white edge for Ivory readability
      SPARK: [214, 132, 24],   // delicate crown dust glint
      ORANGE_RIM: [232, 102, 22],
      FRAME_DOT: [188, 178, 164],
    },
    dark: {
      GB: [248, 204, 84],
      GM: [224, 168, 46],
      GD: [176, 122, 24],
      SWEEP: [255, 242, 186],
      JS: [104, 154, 240],
      JR: [230, 88, 106],
      JE: [86, 204, 142],
      PF: [226, 152, 156],
      PB: [236, 168, 172],
      PS: [204, 128, 134],
      SL: [248, 198, 200],
      SM: [224, 148, 152],
      SB: [192, 116, 122],
      SN: [112, 58, 64],
      EI: [24, 20, 18],
      EW: [248, 244, 238],
      EW_OUT: [168, 158, 148],
      SPARK: [248, 194, 72],
      ORANGE_RIM: [255, 118, 38],
      FRAME_DOT: [96, 86, 74],
    },
  };

  // Monospace cell geometry: 7 cols x 4 rows per Minecraft pixel = ~1:1 square
  // Plus a 3-col / 1-row ambient crown-sparkle margin around the 8x8 head
  var PX_COLS = 7;
  var PX_ROWS = 4;
  var PAD_X = 6;
  var PAD_TOP = 3;
  var PAD_BOT = 1;
  var TOTAL_COLS = 8 * PX_COLS + PAD_X * 2; // 68 cols
  var TOTAL_ROWS = 8 * PX_ROWS + PAD_TOP + PAD_BOT; // 36 rows

  var DENSITY_RAMP = ['.', ':', '+', '=', '%', '#', '@'];

  // Deterministic subtle noise hash per cell
  function cellHash(c, r) {
    var x = Math.sin(c * 127.1 + r * 311.7) * 43758.5453123;
    return x - Math.floor(x);
  }

  // Subtle ambient sparkles floating gently near the golden crown
  var SPARKLES = [
    { col: 2, row: 1, glyph: '+', phase: 0.2, speed: 0.9 },
    { col: 4, row: 5, glyph: '.', phase: 1.7, speed: 1.1 },
    { col: 1, row: 9, glyph: ':', phase: 3.0, speed: 0.7 },
    { col: 19, row: 0, glyph: '.', phase: 0.8, speed: 1.0 },
    { col: 36, row: 1, glyph: '+', phase: 2.3, speed: 0.85 },
    { col: 51, row: 0, glyph: ':', phase: 4.1, speed: 0.75 },
    { col: 64, row: 2, glyph: '+', phase: 1.2, speed: 0.95 },
    { col: 66, row: 7, glyph: '.', phase: 3.6, speed: 1.05 },
    { col: 63, row: 12, glyph: ':', phase: 5.0, speed: 0.8 },
    { col: 3, row: 16, glyph: '.', phase: 2.6, speed: 0.65 },
  ];

  // Quiet subtle crown baseline dots on sides of snout (editorial rhythm)
  var AMBIENT_MARKS = [
    { col: 2, row: 26, ch: '.' },
    { col: 65, row: 24, ch: '.' },
    { col: 63, row: 31, ch: ':' },
    { col: 4, row: 30, ch: ':' },
  ];

  function mixRgb(a, b, t) {
    var k = Math.max(0, Math.min(1, t));
    return [
      Math.round(a[0] + (b[0] - a[0]) * k),
      Math.round(a[1] + (b[1] - a[1]) * k),
      Math.round(a[2] + (b[2] - a[2]) * k),
    ];
  }

  function rgbStr(rgb, alpha) {
    if (alpha === undefined || alpha >= 0.999) {
      return 'rgb(' + rgb[0] + ',' + rgb[1] + ',' + rgb[2] + ')';
    }
    return 'rgba(' + rgb[0] + ',' + rgb[1] + ',' + rgb[2] + ',' + alpha.toFixed(3) + ')';
  }

  // Pick a crisp glyph based on pixel role and local sub-pixel bevel
  function baseGlyph(kind, lc, lr, noise) {
    var isEdge = lc === 0 || lc === PX_COLS - 1 || lr === 0 || lr === PX_ROWS - 1;
    var isInnerEdge = lc === 1 || lc === PX_COLS - 2;

    if (kind === 'EI') {
      return isEdge && noise > 0.55 ? '#' : '@';
    }
    if (kind === 'EW') {
      return (lc === 0 || lc === PX_COLS - 1 || lr === 0 || lr === PX_ROWS - 1) ? '+' : '=';
    }
    if (kind === 'SN') {
      return (lr === 0 || lr === PX_ROWS - 1) ? '#' : '@';
    }
    if (kind === 'JS' || kind === 'JR' || kind === 'JE') {
      if (lc >= 2 && lc <= 4 && lr >= 1 && lr <= 2) return '@';
      return isEdge ? '%' : '#';
    }
    if (kind === 'GB') {
      return isEdge ? '%' : '#';
    }
    if (kind === 'GM') {
      if (lr === 0) return '#';
      return isEdge ? '=' : '%';
    }
    if (kind === 'GD') {
      return lr === PX_ROWS - 1 ? '@' : '#';
    }
    if (kind === 'SL') {
      return isEdge ? '+' : '=';
    }
    if (kind === 'SM') {
      return isEdge ? ':' : '+';
    }
    if (kind === 'SB') {
      return isEdge ? '=' : '#';
    }
    if (kind === 'PS') {
      return isInnerEdge ? '%' : '#';
    }
    if (kind === 'PF') {
      return isEdge ? '=' : '+';
    }
    // PB pastel pink face
    if (isEdge && noise > 0.65) return '=';
    return noise > 0.72 ? '#' : '%';
  }

  function isCrown(kind) {
    return kind === 'GB' || kind === 'GM' || kind === 'GD' || kind === 'JS' || kind === 'JR' || kind === 'JE';
  }

  // Runtime state
  var reducedMotion = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  var width = 0;
  var height = 0;
  var dpr = 1;
  var cellW = 6;
  var cellH = 8;
  var fontSize = 8;
  var offsetX = 0;
  var offsetY = 0;

  var rafId = 0;
  var isVisible = true;
  var startTime = performance.now();
  var pointerX = 0.5;
  var pointerY = 0.35;
  var targetPointerX = 0.5;
  var targetPointerY = 0.35;
  var pointerActive = false;

  // Periodic natural blink timer
  var nextBlinkAt = 4.2;
  var blinkDuration = 0.19;

  function resize() {
    var rect = canvas.getBoundingClientRect();
    if (rect.width < 10 || rect.height < 10) return;

    dpr = Math.min(window.devicePixelRatio || 1, 2);
    width = rect.width;
    height = rect.height;

    canvas.width = Math.round(width * dpr);
    canvas.height = Math.round(height * dpr);
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

    // Measure monospace width ratio so the 8x8 pig head stays visually square
    var probeSize = 16;
    ctx.font = '700 ' + probeSize + 'px "Noto Sans Mono", ui-monospace, SFMono-Regular, Menlo, monospace';
    var charRatio = ctx.measureText('#').width / probeSize;
    if (!isFinite(charRatio) || charRatio < 0.45 || charRatio > 0.85) {
      charRatio = 0.6;
    }

    var usableW = width * 0.96;
    var usableH = height * 0.95;

    var sizeByW = usableW / (TOTAL_COLS * charRatio);
    var sizeByH = usableH / (TOTAL_ROWS * 1.02);
    fontSize = Math.max(4.5, Math.min(sizeByW, sizeByH));

    cellW = fontSize * charRatio;
    cellH = fontSize * 1.02;

    var gridW = TOTAL_COLS * cellW;
    var gridH = TOTAL_ROWS * cellH;
    offsetX = (width - gridW) * 0.5;
    offsetY = (height - gridH) * 0.5;
  }

  function currentPalette() {
    return document.documentElement.getAttribute('data-theme') === 'dark' ? PALETTES.dark : PALETTES.light;
  }

  function renderFrame(elapsedSec) {
    if (width < 10 || height < 10) return;

    var pal = currentPalette();
    ctx.clearRect(0, 0, width, height);

    // Ease pointer highlight smoothly
    var ease = reducedMotion ? 1 : 0.08;
    pointerX += (targetPointerX - pointerX) * ease;
    pointerY += (targetPointerY - pointerY) * ease;

    // Gentle organic vertical breathing float (zero layout shift)
    var breathY = reducedMotion ? 0 : Math.sin(elapsedSec * 1.35) * (cellH * 0.16);

    // Periodic diagonal specular sweep across the golden crown every 4.6 seconds
    var sweepCycle = 4.6;
    var sweepPhase = (elapsedSec % sweepCycle) / 1.35; // active during first 1.35s of cycle
    var sweepPos = sweepPhase <= 1.0 ? -0.3 + sweepPhase * 1.6 : -99;

    // Natural eye-blink envelope (0 = open, 1 = closed)
    var blink = 0;
    if (!reducedMotion) {
      if (elapsedSec > nextBlinkAt + blinkDuration) {
        nextBlinkAt = elapsedSec + 4.4 + ((Math.sin(elapsedSec * 13.7) * 0.5 + 0.5) * 2.2);
      } else if (elapsedSec >= nextBlinkAt) {
        var bp = (elapsedSec - nextBlinkAt) / blinkDuration;
        blink = Math.sin(bp * Math.PI);
      }
    }

    ctx.font = '700 ' + fontSize.toFixed(2) + 'px "Noto Sans Mono", ui-monospace, SFMono-Regular, Menlo, monospace';
    ctx.textBaseline = 'top';
    ctx.textAlign = 'left';

    var gridX = offsetX;
    var gridY = offsetY + breathY;

    // 1. Subtle ambient crown sparkles (airy, never noisy)
    for (var s = 0; s < SPARKLES.length; s++) {
      var sp = SPARKLES[s];
      var twinkle = reducedMotion
        ? 0.42
        : 0.18 + 0.62 * Math.pow(Math.sin(elapsedSec * sp.speed + sp.phase) * 0.5 + 0.5, 2);
      ctx.fillStyle = rgbStr(pal.SPARK, twinkle);
      ctx.fillText(sp.glyph, gridX + sp.col * cellW, gridY + sp.row * cellH);
    }

    // 2. Quiet framing dots beside lower jaw
    for (var m = 0; m < AMBIENT_MARKS.length; m++) {
      var am = AMBIENT_MARKS[m];
      ctx.fillStyle = rgbStr(pal.FRAME_DOT, 0.55);
      ctx.fillText(am.ch, gridX + am.col * cellW, gridY + am.row * cellH);
    }

    // 3. Draw the 8x8 Technoblade Minecraft Pig + Gold Crown
    var headStartCol = PAD_X;
    var headStartRow = PAD_TOP;
    var headW = 8 * PX_COLS;
    var headH = 8 * PX_ROWS;

    for (var pr = 0; pr < 8; pr++) {
      for (var pc = 0; pc < 8; pc++) {
        var kind = PIXELS[pr][pc];

        // Natural eyelid close on eye row (row 3)
        var effectiveKind = kind;
        var blinkingCell = false;
        if (pr === 3 && (kind === 'EI' || kind === 'EW') && blink > 0.45) {
          effectiveKind = 'PS';
          blinkingCell = true;
        }

        var baseColor = pal[effectiveKind];

        for (var lr = 0; lr < PX_ROWS; lr++) {
          for (var lc = 0; lc < PX_COLS; lc++) {
            var col = headStartCol + pc * PX_COLS + lc;
            var row = headStartRow + pr * PX_ROWS + lr;
            var nx = (col - headStartCol) / headW;
            var ny = (row - headStartRow) / headH;

            var noise = cellHash(col, row);
            var ch = baseGlyph(effectiveKind, lc, lr, noise);
            var color = baseColor;
            var alpha = 0.96;

            // Keep outer sclera crisp against Ivory background
            if (effectiveKind === 'EW') {
              if (lc === 0 || lc === PX_COLS - 1 || lr === 0 || lr === PX_ROWS - 1) {
                color = pal.EW_OUT;
                alpha = 0.72;
              } else {
                alpha = 0.92;
              }
            }

            // Crown diagonal specular glint sweep
            if (isCrown(effectiveKind)) {
              var diag = nx * 0.85 + ny * 0.35;
              var sweepDist = Math.abs(diag - sweepPos);
              var sweepGain = sweepPos > -10 ? Math.max(0, 1 - sweepDist / 0.14) : 0;

              // Subtle pointer sheen on desktop hover
              var ptrGain = 0;
              if (pointerActive) {
                var pd = Math.hypot(nx - pointerX, ny - pointerY);
                ptrGain = Math.max(0, 1 - pd / 0.38) * 0.42;
              }

              var glint = Math.min(1, sweepGain * sweepGain * 0.92 + ptrGain);
              if (glint > 0.05) {
                color = mixRgb(color, pal.SWEEP, glint);
                if (glint > 0.55 && ch !== '@') ch = '@';
                else if (glint > 0.28 && (ch === '=' || ch === '%')) ch = '#';
              } else if (!reducedMotion && effectiveKind !== 'GD') {
                // Soft living micro-shimmer on gold band
                var sh = Math.sin(elapsedSec * 1.9 + col * 0.33 + row * 0.45);
                if (sh > 0.82 && ch === '%') ch = '#';
              }

              // Very delicate Sednium Orange warmth on bottom crown corner pixels
              if (pr === 2 && (pc === 0 || pc === 7) && lr === PX_ROWS - 1 && glint < 0.2) {
                color = mixRgb(color, pal.ORANGE_RIM, 0.22);
              }
            } else if (!blinkingCell && effectiveKind !== 'EI' && effectiveKind !== 'EW' && effectiveKind !== 'SN') {
              // Subtle ambient shimmer & pointer warmth across pastel-pink skin
              if (!reducedMotion) {
                var wave = Math.sin(elapsedSec * 1.2 + nx * 4.5 + ny * 2.8);
                if (wave > 0.88 && ch === '%') ch = '#';
                else if (wave < -0.9 && ch === '%') ch = '=';
                else if (wave > 0.86 && ch === '+') ch = '=';
              }

              if (pointerActive) {
                var pDist = Math.hypot(nx - pointerX, ny - pointerY);
                var pGlow = Math.max(0, 1 - pDist / 0.34) * 0.16;
                if (pGlow > 0.02) {
                  color = mixRgb(color, [255, 224, 220], pGlow);
                }
              }

              // Subtle top/left pixel shading for tactile Minecraft depth
              if (lr === 0 && pr >= 4 && pr <= 6) {
                alpha = 0.88;
              } else if (lr === PX_ROWS - 1 && pr === 7) {
                color = mixRgb(color, pal.PS, 0.32);
              }
            }

            // Soften outer snout blink line slightly
            if (blinkingCell && (lr === 0 || lr === PX_ROWS - 1)) {
              color = mixRgb(pal.PB, pal.PS, 0.35);
              ch = '=';
            } else if (blinkingCell) {
              color = pal.EI;
              ch = (lr === 1) ? '=' : '-';
            }

            // Occasional subtle density variation on side pixels
            if (effectiveKind === 'PB' && (pc === 0 || pc === 7) && (lc === 0 || lc === PX_COLS - 1)) {
              ch = DENSITY_RAMP[Math.min(DENSITY_RAMP.length - 1, Math.max(2, Math.floor(noise * 3) + 3))];
              alpha = 0.86;
            }

            ctx.fillStyle = rgbStr(color, alpha);
            ctx.fillText(ch, gridX + col * cellW, gridY + row * cellH);
          }
        }
      }
    }
  }

  function tick(now) {
    if (!isVisible || document.hidden) {
      rafId = 0;
      return;
    }
    var elapsedSec = (now - startTime) / 1000;
    renderFrame(elapsedSec);
    if (!reducedMotion) {
      rafId = window.requestAnimationFrame(tick);
    }
  }

  function startLoop() {
    if (reducedMotion || !isVisible || document.hidden) {
      renderFrame(0.65); // Crisp balanced static frame
      return;
    }
    if (!rafId) {
      rafId = window.requestAnimationFrame(tick);
    }
  }

  function stopLoop() {
    if (rafId) {
      window.cancelAnimationFrame(rafId);
      rafId = 0;
    }
  }

  // Pointer light reaction (desktop/fine pointers)
  canvas.addEventListener('pointermove', function (e) {
    var rect = canvas.getBoundingClientRect();
    if (!rect.width || !rect.height) return;
    targetPointerX = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width));
    targetPointerY = Math.max(0, Math.min(1, (e.clientY - rect.top) / rect.height));
    pointerActive = true;
    if (reducedMotion) renderFrame(0.65);
  }, { passive: true });

  canvas.addEventListener('pointerleave', function () {
    pointerActive = false;
    targetPointerX = 0.5;
    targetPointerY = 0.35;
    if (reducedMotion) renderFrame(0.65);
  }, { passive: true });

  // Pause animation when off-screen or tab hidden
  if ('IntersectionObserver' in window) {
    var io = new IntersectionObserver(function (entries) {
      isVisible = entries[0] ? entries[0].isIntersecting : true;
      if (isVisible) startLoop();
      else stopLoop();
    }, { threshold: 0.05 });
    io.observe(canvas);
  }

  document.addEventListener('visibilitychange', function () {
    if (document.hidden) stopLoop();
    else startLoop();
  });

  // React cleanly when optional theme toggle switches light <-> dark
  var observer = new MutationObserver(function () {
    renderFrame(reducedMotion ? 0.65 : (performance.now() - startTime) / 1000);
  });
  observer.observe(document.documentElement, { attributes: true, attributeFilter: ['data-theme'] });

  // Debounced resize + font-load redraw
  var resizeTimer = 0;
  window.addEventListener('resize', function () {
    window.clearTimeout(resizeTimer);
    resizeTimer = window.setTimeout(function () {
      resize();
      renderFrame(reducedMotion ? 0.65 : (performance.now() - startTime) / 1000);
    }, 60);
  }, { passive: true });

  resize();
  startLoop();

  if (document.fonts && document.fonts.ready) {
    document.fonts.ready.then(function () {
      resize();
      renderFrame(reducedMotion ? 0.65 : (performance.now() - startTime) / 1000);
    });
  }
})();
