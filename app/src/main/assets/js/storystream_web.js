/*
 * StoryStream page engine, injected into browser pages. Self-contained and safe to inject twice.
 * Every public function returns a JSON string. It walks the live DOM rather than a clone, because
 * only the live DOM knows what is hidden.
 */
(function () {
  'use strict';

  if (window.__storystream) return;

  var SKIP_TAGS = /^(script|style|nav|header|footer|aside|form|noscript|iframe|template|button|select|input|textarea|svg|canvas|video|audio|dialog)$/;
  var SKIP_ROLES = /^(navigation|banner|contentinfo|complementary|dialog)$/;
  var JUNK_WORDS = /^(ad|ads|advert|advertisement|adsbygoogle|comment|comments|disqus|sidebar|share|sharing|social|related|promo|sponsored|cookie|popup|modal|newsletter|breadcrumb|breadcrumbs|pagination)$/i;
  // "has-sidebar" describes a page layout, not a sidebar.
  var MODIFIER_PREFIX = /^(has|with|no|without|is)[-_]/i;
  var BLOCK_TAGS = /^(address|article|aside|blockquote|body|dd|details|div|dl|dt|fieldset|figcaption|figure|footer|h[1-6]|header|hr|li|main|nav|ol|p|pre|section|summary|table|tbody|td|tfoot|th|thead|tr|ul)$/;
  var CANDIDATE_SELECTOR = 'article, main, section, div, td';
  var CONTAINER_TAGS = /^(article|main|section|div|table|tbody|tr|td|ul|ol)$/;
  var HIGHLIGHT_CLASS = 'storystream-highlight';
  var PREVIEW_LENGTH = 200;

  var picker = null;
  var highlighted = [];
  var lastRoot = null;

  // ---- DOM helpers ----

  function tagOf(el) {
    return (el.localName || '').toLowerCase();
  }

  function hasJunkName(el) {
    var names = ((el.getAttribute('class') || '') + ' ' + (el.id || '')).split(/\s+/);
    return names.some(function (name) {
      if (!name || MODIFIER_PREFIX.test(name)) return false;
      return name.split(/[-_]+/).some(function (word) { return JUNK_WORDS.test(word); });
    });
  }

  function holdsMostOfPage(el) {
    return el.textContent.length > document.body.textContent.length * 0.5;
  }

  function isHidden(el) {
    var style = window.getComputedStyle(el);
    return style.display === 'none' || style.visibility === 'hidden';
  }

  function isSkipped(el) {
    var tag = tagOf(el);
    if (tag === 'body' || tag === 'main' || tag === 'article') return isHidden(el);
    // Some sites wrap the whole page in one <form>.
    if (SKIP_TAGS.test(tag) && !(tag === 'form' && holdsMostOfPage(el))) return true;
    if (SKIP_ROLES.test(el.getAttribute('role') || '')) return true;
    if (el.getAttribute('aria-hidden') === 'true') return true;
    if (hasJunkName(el) && !holdsMostOfPage(el)) return true;
    return isHidden(el);
  }

  function isBlock(el) {
    if (BLOCK_TAGS.test(tagOf(el))) return true;
    var display = window.getComputedStyle(el).display;
    return display === 'block' || display === 'flex' || display === 'grid' || display === 'list-item';
  }

  // ---- Text extraction ----

  function tidy(text) {
    return text
      .replace(/[​﻿­]/g, '')
      .replace(/[ \t\r\f\v ]+/g, ' ')
      .replace(/ *\n */g, '\n')
      .replace(/\n{3,}/g, '\n\n')
      .trim();
  }

  /**
   * Paragraph-separated text of `root`. The root itself is never filtered out: the caller chose it.
   * With `from` (a collapsed range), only text at or after that point is included.
   */
  function extractText(root, from) {
    var parts = [];

    function walk(node, preformatted) {
      if (node.nodeType === Node.TEXT_NODE) {
        var value = node.nodeValue;
        if (from) {
          if (node === from.startContainer) value = value.slice(from.startOffset);
          else if (from.comparePoint(node, 0) < 0) return;
        }
        parts.push(preformatted ? value : value.replace(/\s+/g, ' '));
        return;
      }
      if (node.nodeType !== Node.ELEMENT_NODE) return;
      if (node !== root && isSkipped(node)) return;
      if (tagOf(node) === 'br') {
        parts.push('\n');
        return;
      }
      var block = isBlock(node);
      var pre = preformatted || /^pre/.test(window.getComputedStyle(node).whiteSpace);
      if (block) parts.push('\n\n');
      for (var child = node.firstChild; child; child = child.nextSibling) walk(child, pre);
      if (block) parts.push('\n\n');
    }

    walk(root, false);
    return tidy(parts.join(''));
  }

  function pageTitle(root) {
    function usable(h1) {
      return h1 && h1.textContent.trim() && !isHidden(h1) && !h1.closest('nav, footer, aside');
    }
    var headings = [];
    if (root) {
      var article = root.closest('article');
      headings = Array.from((article || root).querySelectorAll('h1'));
    }
    var all = Array.from(document.querySelectorAll('h1'));
    var outsideBanner = all.filter(function (h1) { return !h1.closest('header') || h1.closest('article'); });
    var h1 = headings.concat(outsideBanner, all).find(usable);
    return tidy(h1 ? h1.textContent.replace(/\s+/g, ' ') : document.title || '');
  }

  // ---- Auto extraction ----

  /** Characters of prose directly in `el`, not counting nested containers. */
  function ownTextLength(el) {
    var total = 0;
    for (var child = el.firstChild; child; child = child.nextSibling) {
      if (child.nodeType === Node.TEXT_NODE) {
        total += child.nodeValue.trim().length;
      } else if (child.nodeType === Node.ELEMENT_NODE && !CONTAINER_TAGS.test(tagOf(child)) && !isSkipped(child)) {
        total += child.textContent.trim().length;
      }
    }
    return total;
  }

  function linkDensity(el) {
    var length = el.textContent.length;
    if (!length) return 1;
    var linked = 0;
    el.querySelectorAll('a').forEach(function (a) { linked += a.textContent.length; });
    return Math.min(1, linked / length);
  }

  function tagBonus(el) {
    var tag = tagOf(el);
    var bonus = tag === 'article' ? 1.4 : tag === 'main' ? 1.2 : 1;
    var names = (el.getAttribute('class') || '') + ' ' + (el.id || '');
    if (/(content|chapter|story|entry|post|article)/i.test(names)) bonus *= 1.25;
    return bonus;
  }

  function insideSkipped(el) {
    for (var node = el; node && node !== document.body; node = node.parentElement) {
      if (isSkipped(node)) return true;
    }
    return false;
  }

  function findArticleRoot() {
    var body = document.body;
    var candidates = Array.from(body.querySelectorAll(CANDIDATE_SELECTOR)).filter(function (el) {
      return !insideSkipped(el);
    });
    var own = new Map();
    candidates.concat(body).forEach(function (el) { own.set(el, ownTextLength(el)); });

    var scores = new Map(own);
    var totals = new Map(own);
    // Document order reversed visits children before their parents.
    for (var i = candidates.length - 1; i >= 0; i--) {
      var el = candidates[i];
      var parent = el.parentElement;
      while (parent && !own.has(parent)) parent = parent.parentElement;
      if (!parent) continue;
      scores.set(parent, scores.get(parent) + own.get(el) * 0.5);
      totals.set(parent, totals.get(parent) + totals.get(el));
    }

    var best = body;
    var bestScore = 0;
    candidates.concat(body).forEach(function (el) {
      var density = linkDensity(el);
      var score = scores.get(el) * (1 - density) * (1 - density) * tagBonus(el);
      if (score > bestScore) {
        best = el;
        bestScore = score;
      }
    });

    // Text split over sibling blocks: widen to their parent.
    while (best !== body) {
      var up = best.parentElement;
      if (!up || up === body || !totals.has(up)) break;
      var siblingText = totals.get(up) - totals.get(best);
      if (siblingText < totals.get(best) * 0.4 || linkDensity(up) > 0.25) break;
      best = up;
    }
    return best;
  }

  // ---- Next-chapter link ----

  function followableUrl(link) {
    if (!link) return null;
    var raw = (link.getAttribute('href') || '').trim();
    if (!raw || /^javascript:/i.test(raw) || (raw.charAt(0) === '#' && raw.charAt(1) !== '/')) return null;
    if (link.getAttribute('aria-disabled') === 'true' || link.classList.contains('disabled')) return null;
    var url = link.href;
    return url === window.location.href ? null : url;
  }

  function findNextUrl() {
    var rel = followableUrl(document.querySelector('a[rel~="next"][href]'));
    if (rel) return rel;

    var patterns = [/\bnext\s*(chapter|part)\b/i, /^\W*next\W*$/i, /\bnext\s*page\b/i];
    var links = Array.from(document.querySelectorAll('a[href]'));
    for (var i = 0; i < patterns.length; i++) {
      for (var j = 0; j < links.length; j++) {
        var link = links[j];
        var label = (link.textContent.trim() || link.getAttribute('aria-label') || link.title || '')
          .replace(/\s+/g, ' ');
        // A long label is a headline that happens to say "next part".
        if (label.length <= 40 && patterns[i].test(label)) {
          var url = followableUrl(link);
          if (url) return url;
        }
      }
    }
    return followableUrl(document.querySelector('link[rel~="next"][href]'));
  }

  // ---- CSS selectors ----

  function isStableName(name) {
    if (!name || name.length > 40 || name === HIGHLIGHT_CLASS) return false;
    if (/\d{3,}/.test(name) || /^(css|sc|jsx)-/.test(name)) return false;
    if (/^(active|hover|focus|selected|current|visible|open)$/i.test(name)) return false;
    // Generated hashes mix digits into the middle of a long name.
    return !(name.length >= 12 && /[a-z]\d+[a-z]+\d/i.test(name));
  }

  function matchesOnly(selector, el) {
    var found = document.querySelectorAll(selector);
    return found.length === 1 && found[0] === el;
  }

  function stableClasses(el) {
    return Array.from(el.classList).filter(isStableName).slice(0, 3)
      .map(function (name) { return '.' + CSS.escape(name); }).join('');
  }

  function buildSelector(el) {
    if (el === document.body) return 'body';
    var tag = CSS.escape(tagOf(el));
    if (isStableName(el.id) && matchesOnly('#' + CSS.escape(el.id), el)) return '#' + CSS.escape(el.id);
    if (tag === 'a' && matchesOnly('a[rel~="next"]', el)) return 'a[rel~="next"]';
    var classes = stableClasses(el);
    if (classes && matchesOnly(tag + classes, el)) return tag + classes;

    var path = [];
    for (var node = el; node && node !== document.body && node !== document.documentElement; node = node.parentElement) {
      if (node !== el && isStableName(node.id) && matchesOnly('#' + CSS.escape(node.id), node)) {
        path.unshift('#' + CSS.escape(node.id));
        return path.join(' > ');
      }
      var nodeClasses = stableClasses(node);
      var segment = CSS.escape(tagOf(node)) + nodeClasses;
      var siblings = node.parentElement ? Array.from(node.parentElement.children) : [node];
      var ambiguous = siblings.some(function (s) { return s !== node && s.matches(segment); });
      if (ambiguous) {
        var sameTag = siblings.filter(function (s) { return tagOf(s) === tagOf(node); });
        segment += ':nth-of-type(' + (sameTag.indexOf(node) + 1) + ')';
      }
      path.unshift(segment);
      // A bare "p:nth-of-type(3)" may be unique here and match something else on the next page.
      if (nodeClasses && matchesOnly(path.join(' > '), el)) return path.join(' > ');
    }
    path.unshift('body');
    return path.join(' > ');
  }

  // ---- Public: extraction ----

  function extractionJson(root, nextUrl, selector) {
    var text = extractText(root);
    lastRoot = root;
    return JSON.stringify({
      ok: text.length > 0,
      title: pageTitle(root),
      text: text,
      nextUrl: nextUrl,
      selector: selector,
      error: text.length > 0 ? null : 'No readable text was found'
    });
  }

  function failure(message) {
    return JSON.stringify({ ok: false, title: '', text: '', nextUrl: null, selector: null, error: message });
  }

  function extractAuto() {
    try {
      var root = findArticleRoot();
      return extractionJson(root, findNextUrl(), buildSelector(root));
    } catch (e) {
      return failure(String(e && e.message || e));
    }
  }

  function extractBySelector(contentSelector, nextSelector) {
    try {
      var root = document.querySelector(contentSelector);
      if (!root) return failure('Nothing on this page matches the saved text area');

      var nextUrl = null;
      var target = null;
      if (nextSelector) {
        try {
          target = document.querySelector(nextSelector);
        } catch (e) {
          target = null;
        }
      }
      if (target) {
        nextUrl = followableUrl(target.closest('a[href]') || target.querySelector('a[href]'));
      } else {
        // No selector, or one that no longer matches: fall back to the usual "next" links.
        nextUrl = findNextUrl();
      }
      return extractionJson(root, nextUrl, contentSelector);
    } catch (e) {
      return failure(String(e && e.message || e));
    }
  }

  // ---- Public: picker ----

  function positionOverlay() {
    if (!picker || !picker.element) return;
    var rect = picker.element.getBoundingClientRect();
    var style = picker.overlay.style;
    style.display = 'block';
    style.left = rect.left + 'px';
    style.top = rect.top + 'px';
    style.width = rect.width + 'px';
    style.height = rect.height + 'px';
  }

  function canExpand(el) {
    var parent = el.parentElement;
    return !!parent && parent !== document.body && parent !== document.documentElement;
  }

  function reportPick() {
    var el = picker.element;
    var text = extractText(el);
    var link = el.closest('a[href]');
    positionOverlay();
    var info = {
      mode: picker.mode,
      selector: buildSelector(el),
      tagName: tagOf(el),
      previewText: text.slice(0, PREVIEW_LENGTH),
      charCount: text.length,
      wordCount: text ? text.split(/\s+/).length : 0,
      href: link ? link.href : null,
      canExpandParent: picker.mode === 'content' && canExpand(el)
    };
    if (window.StoryStreamBridge) window.StoryStreamBridge.onElementPicked(JSON.stringify(info));
  }

  function onPickerClick(event) {
    event.preventDefault();
    event.stopImmediatePropagation();
    var el = event.target;
    if (el && el.nodeType !== Node.ELEMENT_NODE) el = el.parentElement;
    if (!el || el === document.body || el === document.documentElement) return;

    if (picker.mode === 'nextLink') {
      el = el.closest('a[href]') || el;
    } else {
      // A tap on a word should pick its paragraph, not the <em> around it.
      while (canExpand(el) && window.getComputedStyle(el).display === 'inline') el = el.parentElement;
    }
    picker.element = el;
    reportPick();
  }

  function stopPicker() {
    if (picker) {
      window.removeEventListener('click', onPickerClick, true);
      window.removeEventListener('scroll', positionOverlay, true);
      window.removeEventListener('resize', positionOverlay);
      picker.overlay.remove();
      picker = null;
    }
    return JSON.stringify({ ok: true });
  }

  function startPicker(mode) {
    stopPicker();
    var overlay = document.createElement('div');
    var style = overlay.style;
    style.position = 'fixed';
    style.display = 'none';
    style.boxSizing = 'border-box';
    style.pointerEvents = 'none';
    style.zIndex = '2147483647';
    style.background = 'rgba(255, 179, 0, 0.25)';
    style.border = '2px solid rgba(255, 160, 0, 0.9)';
    style.borderRadius = '4px';
    // Outside <body>, so it does not disturb the selectors built for body's descendants.
    document.documentElement.appendChild(overlay);

    picker = { mode: mode === 'nextLink' ? 'nextLink' : 'content', overlay: overlay, element: null };
    window.addEventListener('click', onPickerClick, true);
    window.addEventListener('scroll', positionOverlay, true);
    window.addEventListener('resize', positionOverlay);
    return JSON.stringify({ ok: true });
  }

  function expandPickerSelection() {
    if (!picker || !picker.element || picker.mode !== 'content' || !canExpand(picker.element)) {
      return JSON.stringify({ ok: false });
    }
    picker.element = picker.element.parentElement;
    reportPick();
    return JSON.stringify({ ok: true });
  }

  // ---- Public: selection ----

  function getSelectionPayload() {
    try {
      var selection = window.getSelection();
      var selectedText = selection && selection.rangeCount && !selection.isCollapsed ? selection.toString() : '';
      if (!selectedText.trim()) {
        return JSON.stringify({
          ok: true, hasSelection: false, selectedText: '', fromSelectionText: '', title: pageTitle(null)
        });
      }

      var range = selection.getRangeAt(0);
      var start = range.startContainer;
      var startElement = start.nodeType === Node.ELEMENT_NODE ? start : start.parentElement;
      var container = startElement.closest('article, main, [role="main"]');
      if (!container) {
        var best = findArticleRoot();
        container = best.contains(start) ? best : document.body;
      }

      var rest = document.createRange();
      rest.setStart(range.startContainer, range.startOffset);
      rest.setEnd(container, container.childNodes.length);
      var from = rest.cloneRange();
      from.collapse(true);

      return JSON.stringify({
        ok: true,
        hasSelection: true,
        selectedText: selectedText,
        fromSelectionText: extractText(container, from) || tidy(selectedText),
        title: pageTitle(container)
      });
    } catch (e) {
      return JSON.stringify({ ok: false, error: String(e && e.message || e) });
    }
  }

  // ---- Public: sentence highlighting ----

  function comparable(text) {
    return text
      .replace(/[​﻿­]/g, '')
      .replace(/[‘’]/g, "'")
      .replace(/[“”]/g, '"')
      .replace(/\s+/g, ' ')
      .toLowerCase();
  }

  /** The first run of text containing `needle`: its block element and the text node it starts in. */
  function findText(root, needle) {
    var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    var block = null;
    var nodes = [];

    function search() {
      var joined = '';
      var starts = nodes.map(function (node) {
        var at = joined.length;
        joined = (joined + comparable(node.nodeValue)).replace(/ {2,}/g, ' ');
        return at;
      });
      var index = joined.indexOf(needle);
      if (index < 0) return null;
      var i = starts.length - 1;
      while (i > 0 && starts[i] > index) i--;
      return { block: block, node: nodes[i] };
    }

    for (var node = walker.nextNode(); node; node = walker.nextNode()) {
      var parent = node.parentElement;
      if (!parent || insideSkipped(parent)) continue;
      var owner = parent;
      while (owner !== root && !isBlock(owner)) owner = owner.parentElement;
      if (owner !== block) {
        var found = search();
        if (found) return found;
        block = owner;
        nodes = [];
      }
      nodes.push(node);
    }
    return search();
  }

  function paint(el) {
    var saved = {
      element: el,
      hadStyle: el.hasAttribute('style'),
      color: el.style.getPropertyValue('background-color'),
      priority: el.style.getPropertyPriority('background-color'),
      wrapped: false
    };
    el.classList.add(HIGHLIGHT_CLASS);
    // Set through the style object, which a page's content security policy does not block.
    el.style.setProperty('background-color', 'rgba(255, 179, 0, 0.35)', 'important');
    highlighted.push(saved);
    return saved;
  }

  function clearHighlight() {
    highlighted.forEach(function (saved) {
      var el = saved.element;
      if (saved.wrapped) {
        if (el.parentNode) {
          while (el.firstChild) el.parentNode.insertBefore(el.firstChild, el);
          el.remove();
        }
        return;
      }
      el.classList.remove(HIGHLIGHT_CLASS);
      if (!el.getAttribute('class')) el.removeAttribute('class');
      if (saved.color) el.style.setProperty('background-color', saved.color, saved.priority);
      else el.style.removeProperty('background-color');
      // getAttribute makes Chrome write the attribute out first; removing it before that does nothing.
      if (!saved.hadStyle && !el.getAttribute('style')) el.removeAttribute('style');
    });
    highlighted = [];
    return JSON.stringify({ ok: true });
  }

  function highlightSentence(snippet) {
    try {
      clearHighlight();
      var firstLine = String(snippet || '').trim().split('\n')[0];
      var needle = comparable(firstLine).trim().slice(0, 60);
      if (!needle) return JSON.stringify({ ok: false });

      var match = (lastRoot && lastRoot.isConnected && findText(lastRoot, needle)) || findText(document.body, needle);
      if (!match) return JSON.stringify({ ok: false });

      var target = match.block;
      var separatedByBreaks = Array.from(target.children).some(function (c) { return tagOf(c) === 'br'; });
      if (separatedByBreaks) {
        // The block is the whole chapter; mark only the line.
        target = document.createElement('span');
        match.node.parentNode.insertBefore(target, match.node);
        target.appendChild(match.node);
        paint(target).wrapped = true;
      } else {
        paint(target);
      }
      target.scrollIntoView({ behavior: 'smooth', block: 'center' });
      return JSON.stringify({ ok: true });
    } catch (e) {
      return JSON.stringify({ ok: false, error: String(e && e.message || e) });
    }
  }

  window.__storystream = Object.freeze({
    extractAuto: extractAuto,
    extractBySelector: extractBySelector,
    startPicker: startPicker,
    stopPicker: stopPicker,
    expandPickerSelection: expandPickerSelection,
    getSelectionPayload: getSelectionPayload,
    highlightSentence: highlightSentence,
    clearHighlight: clearHighlight
  });
})();
