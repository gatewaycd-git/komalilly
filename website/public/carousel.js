// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
// komalilly.app: the home page's pictures as a carousel that moves on by itself every few seconds. It holds still
// while the pointer or keyboard is on it, for a while after someone swipes or clicks, while the tab is hidden, and
// for good once Pause is pressed. Without this script the pictures are a row that swipes side to side.
(function () {
  var box = document.getElementById("shots");
  var track = box && box.querySelector(".track");
  if (!track || track.children.length < 2) return;
  var count = track.children.length;
  var EVERY_MS = 5000;
  var HOLD_AFTER_USE_MS = 10000;
  var smooth = !(window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches);
  var hovered = false, focused = false, stopped = false, lastUse = 0;

  function current() {
    var width = track.clientWidth || 1;
    return Math.max(0, Math.min(count - 1, Math.round(track.scrollLeft / width)));
  }
  function show(index) {
    var target = ((index % count) + count) % count;
    var left = target * track.clientWidth;
    try {
      track.scrollTo({ left: left, behavior: smooth ? "smooth" : "auto" });
    } catch (e) {
      track.scrollLeft = left; // browsers without scrollTo options
    }
  }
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
  arrows.appendChild(button("arrow prev", "‹", "Previous picture", function () { show(current() - 1); }));
  arrows.appendChild(button("arrow next", "›", "Next picture", function () { show(current() + 1); }));
  box.appendChild(arrows);

  var controls = document.createElement("div");
  controls.className = "controls";
  var dots = [];
  for (var i = 0; i < count; i++) {
    (function (n) {
      var d = button("dot", "", "Picture " + (n + 1) + " of " + count, function () { show(n); });
      dots.push(d);
      controls.appendChild(d);
    })(i);
  }
  var pause = button("pause", "Pause", "Pause the pictures", function () {
    stopped = !stopped;
    pause.textContent = stopped ? "Play" : "Pause";
    pause.setAttribute("aria-label", stopped ? "Play the pictures" : "Pause the pictures");
  });
  controls.appendChild(pause);
  box.appendChild(controls);

  function mark() {
    var at = current();
    for (var j = 0; j < dots.length; j++) dots[j].setAttribute("aria-current", j === at ? "true" : "false");
  }
  var pending = false;
  track.addEventListener("scroll", function () {
    if (pending) return;
    pending = true;
    window.requestAnimationFrame(function () { pending = false; mark(); });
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
    if (e.key === "ArrowRight") { e.preventDefault(); show(current() + 1); }
    if (e.key === "ArrowLeft") { e.preventDefault(); show(current() - 1); }
  });

  window.setInterval(function () {
    if (stopped || hovered || focused || document.hidden) return;
    if (Date.now() - lastUse < HOLD_AFTER_USE_MS) return;
    show(current() + 1);
  }, EVERY_MS);
})();
