<!-- Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see the main README.md, "About this fork". -->
# komalilly.app

The project's home page, the guide to using the app, and the privacy policy: static files, nothing loaded from other
sites. Three small scripts of its own: `public/get-os.js` names the package for the visitor's system under the home
page's download button, `public/carousel.js` moves the pictures, and `public/guide.js` searches the guide. Every page
works without them.

- `public/` is the site exactly as served. Point the host at it, with no build step (Cloudflare Pages: build command
  empty, output directory `website/public`; `public/_headers` sets its security headers there).
- `build.py` writes `public/index.html`, `public/guide/index.html` and `public/privacy/index.html`; the privacy page is
  made from `PRIVACY_POLICY.MD` at the top of the repository, so the two can't differ. After changing any of them, run
  `python website/build.py` and commit what it writes.
- `guide.md` is the guide's text and `guide.py` makes the page from it; the top of `guide.py` says how to write in it.
  The contents list and the search follow from the text. A button or setting written as `[[Sign in]]` has to be in the
  app's own `strings.xml`: if the app renames it, the build stops and says which one, and writes nothing.
  `GUIDE_VERSION` in `build.py` is the version the guide was checked against; read the guide through before raising it.
- `public/style.css` has the colours and type of the project dashboard, light or dark by the visitor's system;
  `mark.svg` is the lily bud. The heading face is Literata SemiBold, cut down to Latin letters
  (`public/fonts`, with its licence, the SIL Open Font License).
