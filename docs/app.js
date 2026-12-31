'use strict';

(function () {
  var REPO_OWNER = 'dearboy9x9';
  var REPO_NAME = 'KeyVN';
  var RELEASES_PAGE_URL = 'https://github.com/' + REPO_OWNER + '/' + REPO_NAME + '/releases/latest';
  var API_LATEST_URL = 'https://api.github.com/repos/' + REPO_OWNER + '/' + REPO_NAME + '/releases/latest';
  var CACHE_KEY = 'keyvn_latest_release_v1';
  var CACHE_TTL_MS = 10 * 60 * 1000; // 10 minutes

  var reducedMotionQuery = window.matchMedia('(prefers-reduced-motion: reduce)');
  function isReducedMotion() {
    return Boolean(reducedMotionQuery && reducedMotionQuery.matches);
  }

  /* ------------------------------------------------------------------
     Toast helper (safe DOM text only)
  ------------------------------------------------------------------ */
  var toastEl = document.getElementById('toast');
  var toastTimer = null;

  function showToast(message) {
    if (!toastEl) return;
    toastEl.textContent = message;
    toastEl.hidden = false;
    if (toastTimer) clearTimeout(toastTimer);
    toastTimer = setTimeout(function () {
      toastEl.hidden = true;
    }, 2400);
  }

  /* ------------------------------------------------------------------
     1. In-App WebView Guard (Zalo / Facebook / Messenger / Instagram)
  ------------------------------------------------------------------ */
  function initWebViewGuard() {
    var ua = navigator.userAgent || '';
    var match = ua.match(/Zalo|FBAN|FBAV|FB_IAB|Messenger|Instagram/i);
    if (!match) return;

    var banner = document.getElementById('webview-banner');
    var textEl = document.getElementById('webview-banner-text');
    var copyBtn = document.getElementById('copy-link-btn');
    if (!banner) return;

    var appName = 'ứng dụng chat';
    if (/Zalo/i.test(ua)) appName = 'Zalo';
    else if (/Messenger/i.test(ua)) appName = 'Messenger';
    else if (/Instagram/i.test(ua)) appName = 'Instagram';
    else if (/FBAN|FBAV|FB_IAB/i.test(ua)) appName = 'Facebook';

    if (textEl) {
      textEl.textContent = '';
      textEl.appendChild(document.createTextNode('Đang mở trong ' + appName + ' — bấm '));
      var strongDots = document.createElement('strong');
      strongDots.textContent = '⋯';
      textEl.appendChild(strongDots);
      textEl.appendChild(document.createTextNode(' góc trên rồi chọn '));
      var strongChrome = document.createElement('strong');
      strongChrome.textContent = 'Mở bằng Chrome';
      textEl.appendChild(strongChrome);
      textEl.appendChild(document.createTextNode(' để tải APK không lỗi.'));
    }

    banner.hidden = false;

    if (copyBtn) {
      copyBtn.addEventListener('click', function () {
        var url = window.location.href;
        if (navigator.clipboard && navigator.clipboard.writeText) {
          navigator.clipboard.writeText(url).then(function () {
            showToast('Đã sao chép link — hãy dán vào Chrome để tải APK');
          }).catch(function () {
            fallbackCopy(url);
          });
        } else {
          fallbackCopy(url);
        }
      });
    }
  }

  function fallbackCopy(text) {
    try {
      var ta = document.createElement('textarea');
      ta.value = text;
      ta.setAttribute('readonly', '');
      ta.style.position = 'fixed';
      ta.style.left = '-9999px';
      document.body.appendChild(ta);
      ta.select();
      document.execCommand('copy');
      document.body.removeChild(ta);
      showToast('Đã sao chép link vào bộ nhớ tạm');
    } catch (e) {
      showToast('Hãy mở link này bằng trình duyệt Chrome');
    }
  }

  /* ------------------------------------------------------------------
     2. Theme Toggle (auto prefers-color-scheme + manual override)
  ------------------------------------------------------------------ */
  function initThemeToggle() {
    var btn = document.getElementById('theme-toggle');
    if (!btn) return;

    function getEffectiveTheme() {
      var attr = document.documentElement.getAttribute('data-theme');
      if (attr === 'dark' || attr === 'light') return attr;
      return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light';
    }

    function syncButtonState() {
      var isDark = getEffectiveTheme() === 'dark';
      btn.setAttribute('aria-pressed', String(isDark));
      btn.setAttribute('aria-label', isDark ? 'Chuyển sang giao diện Sáng' : 'Chuyển sang giao diện Tối');
    }

    syncButtonState();

    btn.addEventListener('click', function () {
      var next = getEffectiveTheme() === 'dark' ? 'light' : 'dark';
      document.documentElement.setAttribute('data-theme', next);
      try {
        localStorage.setItem('keyvn-theme', next);
      } catch (e) {}
      syncButtonState();
    });
  }

  /* ------------------------------------------------------------------
     3. Mini Interactive Demo (4 real scenarios + Live Recalc 1s + 1-Backspace)
  ------------------------------------------------------------------ */
  var DEMO_SCENARIOS = {
    court: {
      type: 'calc',
      input: '2 tiếng x 120k =',
      result: '240.000',
      plainCopy: '240000',
      altInput: '3 tiếng x 120k =',
      altResult: '360.000',
      altPlainCopy: '360000',
      note: 'Tự động sao chép số trơn 240000 vào Clipboard để dán chuyển khoản. Khi sửa lại công thức, KeyVN tự tính lại sau 1 giây.'
    },
    badminton: {
      type: 'calc',
      input: '2 cước 66u x 180k + 30gen x 1000 =',
      result: '390.000',
      plainCopy: '390000',
      note: 'Thông minh bỏ qua mã cước 66u, tự tách đơn vị viết dính 30gen và tính tổng chuẩn xác ngay sau dấu =.'
    },
    hotel: {
      type: 'calc',
      input: 'Phòng 2411, 2 đêm x 1,4tr - cọc 500k =',
      result: '2.300.000',
      plainCopy: '2300000',
      note: 'Bỏ qua số phòng 2411, hiểu đơn vị triệu (1,4tr) và phép trừ tiền cọc ngay trong tin nhắn gửi khách.'
    },
    shortcut: {
      type: 'shortcut',
      trigger: 'stk ',
      expanded: 'STK: 1903 6868 8888 — Techcombank — Nguyen Van A',
      note: 'Gõ từ tắt + dấu cách là bung trọn thông tin. Bấm 1 phím Backspace ngay sau đó để hoàn tác về "stk " nếu không muốn bung.'
    }
  };

  function initInteractiveDemo() {
    var chipsContainer = document.querySelector('.demo-chips-shell');
    var sliderEl = document.getElementById('demo-slider');
    var chips = Array.prototype.slice.call(document.querySelectorAll('.demo-chip'));
    var stageEl = document.getElementById('demo-stage');
    var typedEl = document.getElementById('demo-typed');
    var resultEl = document.getElementById('demo-result');
    var statusPillEl = document.getElementById('demo-status-pill');
    var actionsEl = document.getElementById('demo-actions');
    var noteEl = document.getElementById('demo-note');
    var replayBtn = document.getElementById('demo-replay-btn');

    if (!chipsContainer || !chips.length || !typedEl || !resultEl) return;

    var activeKey = 'court';
    var timers = [];
    var shortcutExpanded = true;
    var courtRecalcMode = false;

    function clearTimers() {
      while (timers.length) {
        clearTimeout(timers.pop());
      }
    }

    function schedule(fn, ms) {
      var id = setTimeout(fn, ms);
      timers.push(id);
      return id;
    }

    function positionSlider(chip) {
      if (!sliderEl || !chip) return;
      var x = chip.offsetLeft;
      var y = chip.offsetTop;
      sliderEl.style.width = chip.offsetWidth + 'px';
      sliderEl.style.height = chip.offsetHeight + 'px';
      sliderEl.style.transform = 'translate3d(' + x + 'px, ' + y + 'px, 0)';
    }

    function setActions(buttons) {
      actionsEl.textContent = '';
      buttons.forEach(function (cfg) {
        var b = document.createElement('button');
        b.type = 'button';
        b.className = 'demo-action-btn pressable';
        b.textContent = cfg.label;
        b.addEventListener('click', cfg.onClick);
        actionsEl.appendChild(b);
      });
    }

    function setResult(text) {
      resultEl.textContent = text;
      resultEl.classList.remove('is-popping');
      if (text && !isReducedMotion()) {
        // Trigger reflow for crisp anchored pop
        void resultEl.offsetWidth;
        resultEl.classList.add('is-popping');
      }
    }

    function renderCalcResult(inputText, resText, plainCopy, scenario) {
      typedEl.textContent = inputText;
      setResult(resText);
      statusPillEl.classList.remove('is-neutral');
      statusPillEl.textContent = '✓ Tự copy ' + plainCopy + ' vào Clipboard';

      var btns = [];
      if (scenario.altInput) {
        btns.push({
          label: courtRecalcMode ? 'Đổi lại 2 tiếng' : 'Thử sửa thành 3 tiếng (Live 1s)',
          onClick: function () {
            clearTimers();
            courtRecalcMode = !courtRecalcMode;
            var targetInput = courtRecalcMode ? scenario.altInput : scenario.input;
            var targetRes = courtRecalcMode ? scenario.altResult : scenario.result;
            var targetPlain = courtRecalcMode ? scenario.altPlainCopy : scenario.plainCopy;

            typedEl.textContent = targetInput;
            statusPillEl.classList.add('is-neutral');
            statusPillEl.textContent = '⏱ Live Recalc: đang tính lại sau 1 giây…';
            setActions([]);

            var delay = isReducedMotion() ? 120 : 1000;
            schedule(function () {
              renderCalcResult(targetInput, targetRes, targetPlain, scenario);
            }, delay);
          }
        });
      }
      setActions(btns);
    }

    function renderShortcutState(scenario, expanded) {
      shortcutExpanded = expanded;
      setResult('');
      if (expanded) {
        typedEl.textContent = scenario.expanded;
        statusPillEl.classList.remove('is-neutral');
        statusPillEl.textContent = '⚡ Đã bung gõ tắt từ "stk "';
        setActions([
          {
            label: '⌫ 1-Backspace (Hoàn tác)',
            onClick: function () {
              renderShortcutState(scenario, false);
            }
          }
        ]);
      } else {
        typedEl.textContent = scenario.trigger;
        statusPillEl.classList.add('is-neutral');
        statusPillEl.textContent = '↩ Đã hoàn tác nguyên văn "stk " chỉ với 1 phím Backspace';
        setActions([
          {
            label: 'Bung lại gõ tắt',
            onClick: function () {
              renderShortcutState(scenario, true);
            }
          }
        ]);
      }
    }

    function runScenario(key) {
      clearTimers();
      activeKey = key;
      courtRecalcMode = false;
      var scenario = DEMO_SCENARIOS[key];
      if (!scenario) return;

      chips.forEach(function (c) {
        var active = c.getAttribute('data-demo') === key;
        c.classList.toggle('is-active', active);
        c.setAttribute('aria-selected', String(active));
        if (active) {
          positionSlider(c);
          if (stageEl) stageEl.setAttribute('aria-labelledby', c.id);
        }
      });

      noteEl.textContent = scenario.note;
      setActions([]);

      if (isReducedMotion()) {
        if (scenario.type === 'calc') {
          renderCalcResult(scenario.input, scenario.result, scenario.plainCopy, scenario);
        } else {
          renderShortcutState(scenario, true);
        }
        return;
      }

      // Smooth typing simulation
      typedEl.textContent = '';
      setResult('');
      statusPillEl.classList.add('is-neutral');
      statusPillEl.textContent = 'Đang gõ trên KeyVN…';

      var fullText = scenario.type === 'calc' ? scenario.input : scenario.trigger;
      var idx = 0;
      var stepMs = scenario.type === 'calc' ? 28 : 95;

      function tick() {
        idx += 1;
        typedEl.textContent = fullText.slice(0, idx);
        if (idx < fullText.length) {
          schedule(tick, stepMs);
        } else {
          schedule(function () {
            if (scenario.type === 'calc') {
              renderCalcResult(scenario.input, scenario.result, scenario.plainCopy, scenario);
            } else {
              renderShortcutState(scenario, true);
            }
          }, 180);
        }
      }

      schedule(tick, 90);
    }

    chips.forEach(function (chip) {
      chip.addEventListener('click', function () {
        var key = chip.getAttribute('data-demo');
        if (key) runScenario(key);
      });
    });

    if (replayBtn) {
      replayBtn.addEventListener('click', function () {
        runScenario(activeKey);
      });
    }

    window.addEventListener('resize', function () {
      var activeChip = chipsContainer.querySelector('.demo-chip.is-active');
      if (activeChip) positionSlider(activeChip);
    });

    // Initial render
    runScenario('court');
  }

  /* ------------------------------------------------------------------
     4. Fetch Latest Release from GitHub API (safe DOM rendering + cache)
  ------------------------------------------------------------------ */
  function isSafeGitHubUrl(url) {
    return typeof url === 'string' &&
      (url.indexOf('https://github.com/') === 0 ||
       url.indexOf('https://objects.githubusercontent.com/') === 0);
  }

  function formatMegabytes(bytes) {
    if (typeof bytes !== 'number' || !isFinite(bytes) || bytes <= 0) return '';
    var mb = bytes / (1024 * 1024);
    try {
      return mb.toLocaleString('vi-VN', { minimumFractionDigits: 1, maximumFractionDigits: 1 }) + ' MB';
    } catch (e) {
      return mb.toFixed(1) + ' MB';
    }
  }

  function formatDateVi(isoString) {
    if (!isoString) return '';
    var date = new Date(isoString);
    if (isNaN(date.getTime())) return '';
    var dd = String(date.getDate()).padStart(2, '0');
    var mm = String(date.getMonth() + 1).padStart(2, '0');
    var yyyy = date.getFullYear();
    return dd + '/' + mm + '/' + yyyy;
  }

  function selectBestApkAsset(assets) {
    if (!Array.isArray(assets) || !assets.length) return null;
    var arm64 = null;
    var firstApk = null;
    for (var i = 0; i < assets.length; i++) {
      var a = assets[i];
      if (!a || typeof a.name !== 'string') continue;
      if (/arm64-v8a.*\.apk$/i.test(a.name)) {
        arm64 = a;
        break;
      }
      if (!firstApk && /\.apk$/i.test(a.name)) {
        firstApk = a;
      }
    }
    return arm64 || firstApk;
  }

  // Safely render limited inline markdown (**bold** and `code`) using pure DOM nodes only
  function appendFormattedInline(parent, text) {
    var tokenRegex = /(\*\*[^*]+\*\*|`[^`]+`)/g;
    var lastIndex = 0;
    var match;

    while ((match = tokenRegex.exec(text)) !== null) {
      if (match.index > lastIndex) {
        parent.appendChild(document.createTextNode(text.slice(lastIndex, match.index)));
      }
      var token = match[0];
      if (token.indexOf('**') === 0) {
        var strong = document.createElement('strong');
        strong.textContent = token.slice(2, -2);
        parent.appendChild(strong);
      } else if (token.indexOf('`') === 0) {
        var code = document.createElement('code');
        code.textContent = token.slice(1, -1);
        parent.appendChild(code);
      }
      lastIndex = tokenRegex.lastIndex;
    }

    if (lastIndex < text.length) {
      parent.appendChild(document.createTextNode(text.slice(lastIndex)));
    }
  }

  function extractLatestBullets(body) {
    if (typeof body !== 'string' || !body.trim()) return [];
    var lines = body.replace(/\r\n/g, '\n').split('\n');
    var bullets = [];
    var seenHeading = false;

    for (var i = 0; i < lines.length; i++) {
      var line = lines[i].trim();
      if (!line) continue;
      if (line === '---' || line === '***') {
        if (bullets.length > 0) break;
        continue;
      }
      if (/^#{1,3}\s+/.test(line)) {
        if (seenHeading && bullets.length > 0) break;
        seenHeading = true;
        continue;
      }
      if (/^[-*•]\s+/.test(line)) {
        bullets.push(line.replace(/^[-*•]\s+/, '').trim());
        if (bullets.length >= 6) break;
      }
    }
    return bullets;
  }

  function applyReleaseToUI(release) {
    var primaryBtn = document.getElementById('primary-download-btn');
    var primaryLabel = document.getElementById('primary-download-label');
    var secondaryBtn = document.getElementById('secondary-download-btn');
    var releaseLink = document.getElementById('release-notes-link');
    var versionEl = document.getElementById('meta-version');
    var sizeEl = document.getElementById('meta-size');
    var dateEl = document.getElementById('meta-date');
    var changelogBadge = document.getElementById('changelog-badge');
    var changelogHeading = document.getElementById('changelog-heading');
    var changelogBody = document.getElementById('changelog-body');

    var tag = (release && typeof release.tag_name === 'string' && release.tag_name.trim()) ? release.tag_name.trim() : '';
    var pageUrl = (release && isSafeGitHubUrl(release.html_url)) ? release.html_url : RELEASES_PAGE_URL;
    var asset = selectBestApkAsset(release && release.assets);
    var downloadUrl = (asset && isSafeGitHubUrl(asset.browser_download_url)) ? asset.browser_download_url : pageUrl;

    if (primaryBtn) primaryBtn.setAttribute('href', downloadUrl);
    if (secondaryBtn) secondaryBtn.setAttribute('href', downloadUrl);
    if (releaseLink) releaseLink.setAttribute('href', pageUrl);

    if (tag) {
      if (versionEl) versionEl.textContent = tag;
      if (primaryLabel) primaryLabel.textContent = 'Tải KeyVN ' + tag + ' (.apk)';
      if (secondaryBtn) secondaryBtn.textContent = 'Tải ngay KeyVN ' + tag + ' (.apk)';
      if (changelogBadge) changelogBadge.textContent = tag;
      if (changelogHeading) changelogHeading.textContent = 'Có gì mới ở bản ' + tag;
    }

    var sizeText = asset ? formatMegabytes(asset.size) : '';
    if (sizeEl) {
      if (sizeText) {
        sizeEl.textContent = sizeText;
        sizeEl.hidden = false;
      } else {
        sizeEl.hidden = true;
      }
    }

    var dateText = formatDateVi(release && release.published_at);
    if (dateEl && dateText) {
      dateEl.textContent = dateText;
      dateEl.hidden = false;
    }

    if (changelogBody) {
      var bullets = extractLatestBullets(release && release.body);
      changelogBody.textContent = '';
      if (bullets.length > 0) {
        var ul = document.createElement('ul');
        ul.className = 'changelog-list';
        bullets.forEach(function (item) {
          var li = document.createElement('li');
          appendFormattedInline(li, item);
          ul.appendChild(li);
        });
        changelogBody.appendChild(ul);
      } else {
        var p = document.createElement('p');
        p.className = 'changelog-placeholder';
        p.textContent = 'Xem danh sách cập nhật chi tiết trên trang GitHub Releases của KeyVN.';
        changelogBody.appendChild(p);
      }
    }
  }

  function applyFallbackUI() {
    var sizeEl = document.getElementById('meta-size');
    var changelogBadge = document.getElementById('changelog-badge');
    var changelogBody = document.getElementById('changelog-body');

    if (sizeEl) sizeEl.textContent = 'Bản phát hành mới nhất';
    if (changelogBadge) changelogBadge.textContent = 'GitHub Releases';
    if (changelogBody) {
      changelogBody.textContent = '';
      var p = document.createElement('p');
      p.className = 'changelog-placeholder';
      p.textContent = 'Không thể tải tự động ghi chú phát hành lúc này. Bấm nút tải ở trên hoặc mở GitHub Releases để lấy bản APK mới nhất.';
      changelogBody.appendChild(p);
    }
  }

  function readCachedRelease() {
    try {
      var raw = sessionStorage.getItem(CACHE_KEY);
      if (!raw) return null;
      var parsed = JSON.parse(raw);
      if (!parsed || typeof parsed.ts !== 'number' || !parsed.data) return null;
      if (Date.now() - parsed.ts > CACHE_TTL_MS) return null;
      return parsed.data;
    } catch (e) {
      return null;
    }
  }

  function writeCachedRelease(data) {
    try {
      sessionStorage.setItem(CACHE_KEY, JSON.stringify({
        ts: Date.now(),
        data: {
          tag_name: data.tag_name,
          html_url: data.html_url,
          published_at: data.published_at,
          body: data.body,
          assets: Array.isArray(data.assets) ? data.assets.map(function (a) {
            return {
              name: a.name,
              size: a.size,
              browser_download_url: a.browser_download_url
            };
          }) : []
        }
      }));
    } catch (e) {}
  }

  function loadLatestRelease() {
    var cached = readCachedRelease();
    if (cached) {
      applyReleaseToUI(cached);
      return;
    }

    if (typeof fetch !== 'function') {
      applyFallbackUI();
      return;
    }

    fetch(API_LATEST_URL, {
      headers: { Accept: 'application/vnd.github+json' }
    })
      .then(function (res) {
        if (!res.ok) throw new Error('HTTP ' + res.status);
        return res.json();
      })
      .then(function (data) {
        writeCachedRelease(data);
        applyReleaseToUI(data);
      })
      .catch(function () {
        applyFallbackUI();
      });
  }

  /* ------------------------------------------------------------------
     Boot
  ------------------------------------------------------------------ */
  initWebViewGuard();
  initThemeToggle();
  initInteractiveDemo();
  loadLatestRelease();
})();
