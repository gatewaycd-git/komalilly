// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
// komalilly.app: the home page's pictures as a carousel that moves on by itself every few seconds. It holds still
// while the pointer or keyboard is on it, for a while after someone swipes or clicks, while the tab is hidden, and
// for good once Pause is pressed. Without this script the pictures are a row that swipes side to side.
//
// It wraps round both ways: a copy of the last slide stands before the first and a copy of the first after the
// last. Moving on from the last slide slides onto the copy of the first, and once it has come to rest there the
// track jumps, with no movement to see, to the real first slide (the same the other way, and for swipes too).
(function () {
  var box = document.getElementById("shots");
  var track = box && box.querySelector(".track");
  if (!track || track.children.length < 2) return;
  var count = track.children.length; // real slides; with the two copies the track holds count + 2
  var EVERY_MS = 5000;
  var HOLD_AFTER_USE_MS = 10000;
  var SETTLE_MS = 150; // no scrolling for this long = the track has come to rest (for browsers without scrollend)
  var smooth = !(window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches);
  var hovered = false, focused = false, stopped = !smooth, lastUse = 0;

  function copyOf(slide) {
    var copy = slide.cloneNode(true);
    copy.setAttribute("aria-hidden", "true");
    copy.setAttribute("inert", "");
    return copy;
  }
  track.insertBefore(copyOf(track.lastElementChild), track.firstElementChild);
  track.appendChild(copyOf(track.children[1]));

  // Positions on the track: 0 is the copy of the last slide, 1..count the real ones, count + 1 the copy of the first.
  function width() { return track.clientWidth || 1; }
  function position() {
    return Math.max(0, Math.min(count + 1, Math.round(track.scrollLeft / width())));
  }
  function realIndex(pos) {
    if (pos <= 0) return count - 1;
    if (pos >= count + 1) return 0;
    return pos - 1;
  }
  function jumpTo(pos) {
    // Straight there with no animation, whatever the stylesheet's scroll-behavior says.
    track.scrollLeft = pos * width();
  }
  function slideTo(pos) {
    var left = pos * width();
    try {
      track.scrollTo({ left: left, behavior: smooth ? "smooth" : "auto" });
    } catch (e) {
      track.scrollLeft = left; // browsers without scrollTo options
    }
  }
  function step(by) {
    var pos = position();
    // Already resting on a copy (the settle check hasn't run yet): stand on the real slide first.
    if (pos === 0) { jumpTo(count); pos = count; }
    if (pos === count + 1) { jumpTo(1); pos = 1; }
    slideTo(pos + by);
  }
  function settle() {
    var pos = position();
    if (Math.abs(track.scrollLeft - pos * width()) > 2) return; // still between two slides
    if (pos === 0) jumpTo(count);
    else if (pos === count + 1) jumpTo(1);
  }
  jumpTo(1);

  function used() { lastUse = Date.now(); }
  function button(cls, text, label, onClick) {
    var b = document.createElement("button");
    b.type = "button";
    b.className = cls;
    b.textContent = text;
    b.setAttribute("aria-label", label);
    b.addEventListener("click", function () { used(); onClick(); });
    return b;
  }

  var arrows = document.createElement("div");
  arrows.className = "arrows";
  arrows.appendChild(button("arrow prev", "‹", "Previous picture", function () { step(-1); }));
  arrows.appendChild(button("arrow next", "›", "Next picture", function () { step(1); }));
  box.appendChild(arrows);

  var controls = document.createElement("div");
  controls.className = "controls";
  var dots = [];
  for (var i = 0; i < count; i++) {
    (function (n) {
      var d = button("dot", "", "Picture " + (n + 1) + " of " + count, function () { slideTo(n + 1); });
      dots.push(d);
      controls.appendChild(d);
    })(i);
  }
  var pause = button("pause", stopped ? "Play" : "Pause", stopped ? "Play the pictures" : "Pause the pictures", function () {
    stopped = !stopped;
    pause.textContent = stopped ? "Play" : "Pause";
    pause.setAttribute("aria-label", stopped ? "Play the pictures" : "Pause the pictures");
  });
  controls.appendChild(pause);
  track.classList.add("enhanced");
  box.appendChild(controls);

  function mark() {
    var at = realIndex(position());
    for (var j = 0; j < dots.length; j++) dots[j].setAttribute("aria-current", j === at ? "true" : "false");
  }
  var pending = false, settleTimer = 0;
  track.addEventListener("scroll", function () {
    window.clearTimeout(settleTimer);
    settleTimer = window.setTimeout(settle, SETTLE_MS);
    if (pending) return;
    pending = true;
    window.requestAnimationFrame(function () { pending = false; mark(); });
  }, { passive: true });
  track.addEventListener("scrollend", settle);
  // A new width (window turned or resized) moves every slide: stand on the same one again.
  // The scroll listener only notes the slide while the width is the one it was measured at.
  var shownBeforeResize = 1, measuredWidth = width();
  window.addEventListener("resize", function () {
    measuredWidth = width();
    jumpTo(shownBeforeResize);
  });
  track.addEventListener("scroll", function () {
    if (width() === measuredWidth) shownBeforeResize = realIndex(position()) + 1;
  }, { passive: true });
  mark();

  box.addEventListener("mouseenter", function () { hovered = true; });
  box.addEventListener("mouseleave", function () { hovered = false; });
  box.addEventListener("focusin", function () { focused = true; });
  box.addEventListener("focusout", function () { focused = false; });
  ["pointerdown", "wheel", "touchstart", "keydown"].forEach(function (name) {
    track.addEventListener(name, used, { passive: true });
  });
  track.addEventListener("keydown", function (e) {
    if (e.key === "ArrowRight") { e.preventDefault(); step(1); }
    if (e.key === "ArrowLeft") { e.preventDefault(); step(-1); }
  });

  window.setInterval(function () {
    if (stopped || hovered || focused || document.hidden) return;
    if (Date.now() - lastUse < HOLD_AFTER_USE_MS) return;
    step(1);
  }, EVERY_MS);
})();
