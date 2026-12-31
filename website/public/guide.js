// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
// komalilly.app/guide/: the search box, and the contents that follow where you are. It reads the page it is on and
// asks nothing of any server. If it can't run, the box stays hidden and the page works as it is: contents, answers.
(function () {
  "use strict";

  // "Can't" and "cant", "é" and "e" are the same to someone searching.
  function plain(text) {
    var small = String(text).toLowerCase().replace(/['’]/g, "");
    if (small.normalize) small = small.normalize("NFD").replace(/[\u0300-\u036f]/g, "");
    return small.replace(/[^\p{L}\p{N}]+/gu, " ").trim();
  }

  // Words that are in every question say nothing about which one is meant.
  var EMPTY = " a am an and any are at be but can cant did didnt do does doesnt dont every for from get have havent hasnt " +
    "how i if im in is isnt it its me my no not of on or says so still that the there this to too up was were what when " +
    "where which why will with you your ";

  function words(text) {
    var all = plain(text).split(" ").filter(Boolean);
    var telling = all.filter(function (w) { return EMPTY.indexOf(" " + w + " ") < 0; });
    return telling.length ? telling : all;
  }

  // The word itself, its beginning ("passw"), or it without its ending ("downloading", "books").
  function forms(word) {
    var out = [word];
    var stem = word.replace(/(ing|ed|es|s)$/, "");
    if (stem.length >= 4 && stem !== word) out.push(stem);
    return out;
  }

  function has(text, word) {
    return forms(word).some(function (form) { return (" " + text).indexOf(" " + form) >= 0; });
  }

  function text(element) { return element ? element.textContent : ""; }

  function readQuestions() {
    return Array.prototype.map.call(document.querySelectorAll(".q"), function (section) {
      var heading = section.querySelector("h3").cloneNode(true);
      var mark = heading.querySelector(".here");
      if (mark) mark.remove();
      var more = section.querySelector(".more");
      var part = section.closest(".part");
      return {
        id: section.id,
        title: text(heading).trim(),
        part: text(part && part.querySelector("h2")).trim(),
        inTitle: plain(text(heading)),
        inWords: plain(section.getAttribute("data-words") || ""),
        inPart: plain(text(part && part.querySelector("h2"))),
        phrases: (section.getAttribute("data-phrases") || "").split(",").map(plain).filter(Boolean),
        inText: plain(text(section)),
        inMore: plain(text(more)),
        more: more
      };
    });
  }

  function whole(text, word) { return (" " + text + " ").indexOf(" " + word + " ") >= 0; }

  // How well a question fits: a word in its title counts most, then its search words, then its topic's title,
  // then its text; and the word itself a little more than one that only begins like it.
  function score(question, asked) {
    var sum = 0, found = 0;
    asked.forEach(function (word) {
      var points = (has(question.inTitle, word) ? 10 : 0) + (has(question.inWords, word) ? 6 : 0) +
        (has(question.inPart, word) ? 2 : 0) + (has(question.inText, word) ? 1 : 0) +
        (whole(question.inTitle, word) ? 2 : 0) + (whole(question.inWords, word) ? 1 : 0);
      if (points) found++;
      sum += points;
    });
    return { sum: sum, found: found };
  }

  function search(questions, query) {
    var asked = words(query);
    if (!asked.length) return [];
    var typed = plain(query);
    // a question with only some of the words comes lower, the fewer the lower; one of its phrases brings it up
    return questions.map(function (question, place) {
      var fit = score(question, asked);
      var isPhrase = question.phrases.some(function (phrase) { return whole(typed, phrase); });
      return { question: question, sum: fit.sum * fit.found / asked.length + (isPhrase ? 40 : 0), place: place };
    }).filter(function (hit) { return hit.sum > 0; })
      .sort(function (a, b) { return b.sum - a.sum || a.place - b.place; })
      .slice(0, 12)
      .map(function (hit) {
        var only = asked.some(function (word) { return has(hit.question.inMore, word); }) &&
          !asked.some(function (word) { return has(hit.question.inTitle, word); });
        return { question: hit.question, opensMore: only };
      });
  }

  function startSearch() {
    var box = document.getElementById("guide-search");
    var input = document.getElementById("q");
    var list = document.getElementById("results");
    var status = document.getElementById("found");
    var contents = document.getElementById("contents");
    var notThere = document.getElementById("not-there");
    if (!box || !input || !list || !status || !contents) return;
    var questions = readQuestions();

    function show() {
      var query = input.value.trim();
      var hits = query ? search(questions, query) : [];
      list.textContent = "";
      hits.forEach(function (hit) {
        var item = document.createElement("li");
        var link = document.createElement("a");
        link.href = "#" + hit.question.id;
        link.textContent = hit.question.title;
        var where = document.createElement("small");
        where.textContent = hit.question.part;
        link.appendChild(where);
        link.addEventListener("click", function () {
          if (hit.opensMore && hit.question.more) hit.question.more.open = true;
        });
        item.appendChild(link);
        list.appendChild(item);
      });
      contents.hidden = hits.length > 0;
      if (notThere) notThere.hidden = !hits.length;
      if (!query) status.textContent = "";
      else if (!hits.length) status.textContent = "Nothing found. Try one other word, or look through the contents below.";
      else status.textContent = hits.length === 1 ? "1 answer" : hits.length + " answers";
    }

    input.addEventListener("input", show);
    input.addEventListener("keydown", function (event) {
      var first = list.querySelector("a");
      if (event.key === "Enter" && first) {
        event.preventDefault();
        first.click();
      } else if (event.key === "Escape" && input.value) {
        event.preventDefault();
        input.value = "";
        show();
      }
    });
    // the way back to the contents, while answers found stand in their place: the contents come back first
    document.querySelectorAll(".to-contents, .to-all").forEach(function (back) {
      back.addEventListener("click", function () {
        if (!contents.hidden) return;
        input.value = "";
        show();
      });
    });
    box.hidden = false;
    show(); // the browser may have kept what was typed before
  }

  // The contents open at the part being read, on a screen wide enough to show them beside the answers.
  function followReading() {
    var beside = window.matchMedia("(min-width: 1000px)");
    var topics = Array.prototype.slice.call(document.querySelectorAll(".contents .topic"));
    var parts = Array.prototype.slice.call(document.querySelectorAll(".part"));
    var sections = Array.prototype.slice.call(document.querySelectorAll(".q"));
    if (!topics.length || topics.length !== parts.length) return;
    var openPart = -1, waiting = false;

    // the last one that begins above this line, a little under the top of the window
    function lastAbove(list) {
      var line = 110, last = -1;
      list.some(function (one, i) {
        if (one.getBoundingClientRect().top > line) return true;
        last = i;
        return false;
      });
      return last;
    }

    function follow() {
      waiting = false;
      if (!beside.matches) return;
      var part = lastAbove(parts), here = lastAbove(sections);
      // at the very end the last questions can't come to the top: there it is the one that was asked for
      var root = document.documentElement;
      if (root.scrollHeight - window.innerHeight - window.scrollY < 2) {
        var askedFor = sections.findIndex(function (one) { return "#" + one.id === window.location.hash; });
        if (askedFor > here) here = askedFor;
      }
      if (part !== openPart) {
        openPart = part;
        topics.forEach(function (topic, i) { topic.open = i === part; });
      }
      var id = here >= 0 ? "#" + sections[here].id : "";
      document.querySelectorAll(".contents a").forEach(function (link) {
        if (link.getAttribute("href") === id) link.setAttribute("aria-current", "true");
        else link.removeAttribute("aria-current");
      });
    }

    window.addEventListener("scroll", function () {
      if (waiting) return;
      waiting = true;
      window.requestAnimationFrame(follow);
    }, { passive: true });
    follow();
  }

  // Printed, every "More detail" is unfolded; the ones that were closed close again afterwards.
  function unfoldForPrint() {
    var unfolded = [];
    window.addEventListener("beforeprint", function () {
      document.querySelectorAll(".more:not([open])").forEach(function (more) {
        more.open = true;
        unfolded.push(more);
      });
    });
    window.addEventListener("afterprint", function () {
      unfolded.forEach(function (more) { more.open = false; });
      unfolded = [];
    });
  }

  // One failing leaves the others, and the page, as they are.
  [startSearch, followReading, unfoldForPrint].forEach(function (start) {
    try { start(); } catch (error) { if (window.console) console.warn("guide.js:", error); }
  });
})();
