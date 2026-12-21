<!-- Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see the main README.md, "About this fork". -->
# komalilly.app

The project's home page and privacy policy: static files, nothing loaded from other sites. Two small
scripts of its own: `public/get-os.js` names the package for the visitor's system under the home page's download
button, and `public/carousel.js` moves the pictures.

- `public/` is the site exactly as served. Point the host at it, with no build step (Cloudflare Pages: build command
  empty, output directory `website/public`; `public/_headers` sets its security headers there).
- `build.py` writes `public/index.html` and `public/privacy/index.html`; the privacy page is made from
  `PRIVACY_POLICY.MD` at the top of the repository, so the two can't differ. After changing either, run
  `python website/build.py` and commit what it writes.
- `public/style.css` has the colours and type of the project dashboard, light or dark by the visitor's system;
  `mark.svg` is the lily bud. The heading face is Literata SemiBold, cut down to Latin letters
  (`public/fonts`, with its licence, the SIL Open Font License).
