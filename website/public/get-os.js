// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
// komalilly.app: under the home page's "Download from GitHub" button, name the package that suits the visitor's
// system. Only a guess from what the browser says about itself; if it can't tell, the line keeps its own words.
(function () {
  var line = document.getElementById("get-os");
  if (!line) return;
  // The user agent first (it names Android and many Linux systems); the platform only when it says nothing.
  function guess(says) {
    if (/Android|CrOS/i.test(says)) return ".apk · Android";
    if (/iPhone|iPad|iPod|Mac/i.test(says)) return null; // no Apple builds: keep the list of systems
    if (/Win/i.test(says)) return ".msi · Windows";
    if (/Ubuntu|Debian|Mint|Pop!?_OS/i.test(says)) return ".deb · Debian/Ubuntu";
    if (/Fedora|Red Hat|openSUSE|SUSE/i.test(says)) return ".rpm · Fedora/openSUSE";
    if (/Linux|X11/i.test(says)) return "AppImage or Flatpak · Linux";
    return undefined;
  }
  var pick = guess(navigator.userAgent || "");
  if (pick === undefined) {
    pick = guess((navigator.userAgentData && navigator.userAgentData.platform) || navigator.platform || "");
  }
  if (pick) line.textContent = pick;
})();
