# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
# Builds komalilly.app into website/public: the home page, and the privacy page made from PRIVACY_POLICY.MD so the
# two never differ. Plain Python, nothing to install: python website/build.py (from anywhere). Run it after changing
# the policy or the pages below, and commit what it writes.
import html
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parent
OUT = HERE / "public"
CONTACT = "gatewaycd@justatheory.me"
OWNER = "justatheory.me llc"
RELEASES = "https://github.com/gatewaycd-git/komalilly/releases/latest"
# GitHub's mark (Octicons mark-github, MIT), for the download button beside the home page's heading.
GITHUB_MARK = (
    '<svg viewBox="0 0 16 16" width="30" height="30" aria-hidden="true" fill="currentColor"><path d="M8 0C3.58 0 0 '
    "3.58 0 8c0 3.54 2.29 6.53 5.47 7.59.4.07.55-.17.55-.38 0-.19-.01-.82-.01-1.49-2.01.37-2.53-.49-2.69-.94-.09-.23-"
    ".48-.94-.82-1.13-.28-.15-.68-.52-.01-.53.63-.01 1.08.58 1.23.82.72 1.21 1.87.87 2.33.66.07-.52.28-.87.51-1.07-1.78"
    "-.2-3.64-.89-3.64-3.95 0-.87.31-1.59.82-2.15-.08-.2-.36-1.02.08-2.12 0 0 .67-.21 2.2.82.64-.18 1.32-.27 2-.27.68 0"
    " 1.36.09 2 .27 1.53-1.04 2.2-.82 2.2-.82.44 1.1.16 1.92.08 2.12.51.56.82 1.27.82 2.15 0 3.07-1.87 3.75-3.65 3.95"
    '.29.25.54.73.54 1.48 0 1.07-.01 1.93-.01 2.2 0 .21.15.46.55.38A8.013 8.013 0 0016 8c0-4.42-3.58-8-8-8z"/></svg>'
)


def inline(text):
    """Markdown inline marks used in the policy: code, bold, links. Everything else is plain text."""
    text = html.escape(text, quote=False)
    text = re.sub(r"`([^`]+)`", r"<code>\1</code>", text)
    text = re.sub(r"\*\*(.+?)\*\*", r"<b>\1</b>", text)
    return re.sub(r"\[([^\]]+)\]\(([^)\s]+)\)", r'<a href="\2">\1</a>', text)


def markdown(source):
    """The small part of Markdown the policy uses: headings, paragraphs, '- ' lists (continued by indented lines)."""
    out, para, items = [], [], []

    def flush():
        if para:
            out.append(f"<p>{inline(' '.join(para))}</p>")
            para.clear()
        if items:
            out.append("<ul>" + "".join(f"<li>{inline(i)}</li>" for i in items) + "</ul>")
            items.clear()

    for line in source.splitlines():
        heading = re.match(r"(#{1,3}) (.+)", line)
        if heading:
            flush()
            level = len(heading[1])
            out.append(f"<h{level}>{inline(heading[2])}</h{level}>")
        elif line.startswith("- "):
            if para:
                flush()
            items.append(line[2:].strip())
        elif line.startswith("  ") and items and line.strip():
            items[-1] += " " + line.strip()
        elif not line.strip():
            flush()
        else:
            if items:
                flush()
            para.append(line.strip())
    flush()
    return "\n".join(out)


def page(title, current, body, description, root, head_extra=""):
    """root: the way back to the site's top from this page ("" or "../"), so the files work opened from a folder too."""
    mark = (HERE / "mark.svg").read_text(encoding="utf-8").strip()
    links = [("index.html", "Home"), ("privacy/index.html", "Privacy")]
    nav = "".join(
        f'<a href="{root}{href}"{" aria-current=page" if href == current else ""}>{label}</a>' for href, label in links
    )
    return f"""<!DOCTYPE html>
<!-- Added in this fork of Komelia (https://github.com/Snd-R/Komelia). Made by website/build.py: edit that, not this. -->
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{html.escape(title)}</title>
<meta name="description" content="{html.escape(description)}">
<link rel="icon" href="{root}favicon.svg" type="image/svg+xml">
<link rel="preload" href="{root}fonts/literata-semibold.woff2" as="font" type="font/woff2" crossorigin>
<link rel="stylesheet" href="{root}style.css">
{head_extra}</head>
<body>
<header><div class="wrap"><a class="brand" href="{root}index.html">{mark}<b>Komalilly</b></a><nav>{nav}</nav></div></header>
<main><div class="wrap">
{body}
</div></main>
<footer><div class="wrap"><span>© 2026 {OWNER}</span><a href="{root}privacy/index.html">Privacy policy</a>
<a href="mailto:{CONTACT}">{CONTACT}</a><span>Built on <a href="https://github.com/Snd-R/Komelia">Komelia</a> by Snd-R</span></div></footer>
</body>
</html>
"""


HOME = """<div class="hero">{mark}<div><h1>A reader for comics, manga and books</h1>
<p class="lead">Komalilly reads your <a href="https://komga.org">Komga</a> libraries, keeps what you download readable
offline, and reads folders of files on the device itself, with no server at all.</p></div>
<a class="get" href="{releases}">{github}<span><b>Download from GitHub</b>
<small id="get-os">Android, Windows and Linux</small></span></a></div>

<div class="g2">
<div class="card"><h3>Read</h3><p>Comics and manga page by page or as one long strip; EPUB books in two readers; PDF
and folders of pictures.</p></div>
<div class="card"><h3>All your servers</h3><p>Every Komga server you use, signed in at once: Home and Browse show them
together, and reading progress stays in step with each.</p></div>
<div class="card"><h3>Offline</h3><p>Download single books or whole series. When a server stops answering, the app
carries on with what is on the device and sends your progress back later.</p></div>
<div class="card"><h3>Local libraries</h3><p>Pick a folder and its series and books show up next to Komga's, read in
place: never copied, moved or deleted.</p></div>
<div class="card"><h3>Find details</h3><p>Look up a series on AniList, MangaUpdates or ComicVine and save what you
choose. Off until you switch it on.</p></div>
<div class="card"><h3>Your look</h3><p>Light, dark and black themes, palettes, typefaces, cover sizes and badges.</p>
</div>
</div>

<h2 class="see">A look inside</h2>
<!-- carousel.js turns this into a carousel that moves by itself; without it the pictures still swipe side to side. -->
<div class="carousel" id="shots" role="region" aria-roledescription="carousel" aria-label="Pictures of the app">
<div class="track" tabindex="0">
<figure class="slide"><div class="frame"><img src="shots/tablet-reader.jpg" width="1280" height="800" loading="lazy"
alt="The reader on a tablet: two comic pages side by side, the reading progress bar beneath"></div>
<figcaption>Two pages side by side on a tablet.</figcaption></figure>
<figure class="slide"><div class="frame"><img src="shots/phone-reader.jpg" width="432" height="960" loading="lazy"
alt="The reader on a phone in continuous mode: one page runs straight into the next"></div>
<figcaption>One long strip on a phone, each page running into the next.</figcaption></figure>
<figure class="slide"><div class="frame"><img src="shots/tablet-home.jpg" width="1280" height="800" loading="lazy"
alt="Home on a tablet: the book being read, the next books in its series, and shelves of covers"></div>
<figcaption>Home picks up where you left off, with the next books in the series.</figcaption></figure>
<figure class="slide"><div class="frame"><img src="shots/phone-libraries.jpg" width="432" height="960" loading="lazy"
alt="Accounts and libraries on a phone: a Komga server and a folder on the device, each with its own name and colour"></div>
<figcaption>Accounts &amp; libraries holds every server and folder, each with its own name and colour.</figcaption></figure>
</div>
</div>
<p class="small">The comics shown are in the public domain.</p>

<h2 class="see" id="get">Get Komalilly</h2>
<p>The first version is 1.0.638. It is free everywhere: if anyone asks you to pay for it, it isn't ours.</p>
<div class="g2">
<div class="card"><h3>Android</h3><p>On <a href="https://play.google.com/store/apps/details?id=app.komalilly.garden">Google
Play</a>, or the APK from the
<a href="https://github.com/gatewaycd-git/komalilly/releases/latest">downloads page</a>. Android 8.0 or newer, phones
and tablets.</p></div>
<div class="card"><h3>Windows</h3><p>The .msi installer from the
<a href="https://github.com/gatewaycd-git/komalilly/releases/latest">downloads page</a>. Windows 10 or 11, 64-bit.</p>
</div>
<div class="card"><h3>Linux</h3><p>A .deb, .rpm, AppImage, .tar.gz or Flatpak from the
<a href="https://github.com/gatewaycd-git/komalilly/releases/latest">downloads page</a>. 64-bit Intel or AMD, with
glibc 2.36 or newer (Debian 12, Ubuntu 23.04, Fedora 37 and later); the Flatpak runs on older systems too.</p></div>
<div class="card"><h3>Which Android one?</h3><p>Google Play's and the APK are the same app and can sit side by side,
but each updates only from where it came.</p>
</div>
</div>
<p class="small">Every download on that page is listed with its SHA-256 sum. The source is on
<a href="https://github.com/gatewaycd-git/komalilly">GitHub</a>.</p>

<div class="card"><h2>Free, and nothing collected</h2><p>No account, no ads, no tracking, no analytics. The app talks
only to the servers and services you choose; the <a href="privacy/index.html">privacy policy</a> says exactly what goes
where.</p></div>

<div class="card"><h2>Where it comes from</h2><p>Komalilly is a fork of <a href="https://github.com/Snd-R/Komelia">Komelia</a>
by Snd-R, made from its release 0.20.0 and distributed under the same Apache License 2.0. It is not affiliated with or
endorsed by the Komelia or Komga projects.</p></div>"""


def main():
    policy = (REPO / "PRIVACY_POLICY.MD").read_text(encoding="utf-8")
    if not policy.lstrip().startswith("# "):
        sys.exit("PRIVACY_POLICY.MD should start with its '# ' title; nothing was written.")
    mark = (HERE / "mark.svg").read_text(encoding="utf-8").strip()
    home = (
        HOME.replace("{mark}", mark.replace('id="disc"', 'id="disc2"').replace("url(#disc)", "url(#disc2)"))
        .replace("{releases}", RELEASES)
        .replace("{github}", GITHUB_MARK)
    )
    pages = {
        OUT / "index.html": page(
            "Komalilly: a reader for comics, manga and books", "index.html", home,
            "Komalilly reads Komga libraries, downloads for offline reading, and local folders of comics, manga and books.",
            "",
            # get-os.js names the package for the visitor's system under the download button; carousel.js moves the
            # pictures. Without them the button still says which systems there are, and the pictures still swipe.
            '<script src="get-os.js" defer></script>\n<script src="carousel.js" defer></script>\n',
        ),
        OUT / "privacy" / "index.html": page(
            "Komalilly privacy policy", "privacy/index.html", f'<article class="doc">\n{markdown(policy)}\n</article>',
            "What Komalilly sends where, and what stays on your device.",
            "../",
        ),
    }
    for path, text in pages.items():
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8", newline="\n")
        print("wrote", path.relative_to(REPO))


if __name__ == "__main__":
    main()
