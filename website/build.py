# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
# Builds komalilly.app into website/public: the home page, the guide made from guide.md (see guide.py), and the privacy
# page made from PRIVACY_POLICY.MD so the two never differ. Plain Python, nothing to install: python website/build.py
# (from anywhere). Run it after changing the policy, the guide or the pages below, and commit what it writes.
import html
import re
import sys
from pathlib import Path

sys.dont_write_bytecode = True  # no __pycache__ beside the site's sources
from guide import STRINGS, Guide, GuideError, app_names  # noqa: E402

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

# Google Play's mark in one color (Simple Icons, CC0), for the button beside it.
PLAY_MARK = (
    '<svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true" fill="currentColor"><path d="M22.018 13.298l'
    "-3.919 2.218-3.515-3.493 3.543-3.521 3.891 2.202a1.49 1.49 0 0 1 0 2.594zM1.337.924a1.486 1.486 0 0 0-.112.568"
    "v21.017c0 .217.045.419.124.6l11.155-11.087L1.337.924zm12.207 10.065l3.258-3.238L3.45.195a1.466 1.466 0 0 0-.946"
    '-.179l11.04 10.973zm0 2.067l-11 10.933c.298.036.612-.016.906-.183l13.324-7.54-3.23-3.21z"/></svg>'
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


def page(title, current, body, description, root, head_extra="", skip=""):
    """root: the way back to the site's top from this page ("" or "../"), so the files work opened from a folder too.
    skip: a first link for those who use the keyboard, seen only when it has the focus."""
    mark = (HERE / "mark.svg").read_text(encoding="utf-8").strip()
    links = [("index.html", "Home"), ("guide/index.html", "Guide"), ("privacy/index.html", "Privacy")]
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
<body>{skip or '<a class="skip" href="#main">Skip to content</a>'}
<header><div class="wrap"><a class="brand" href="{root}index.html">{mark}<b>Komalilly</b></a><nav aria-label="Site">{nav}</nav></div></header>
<main id="main">
{body}
</main>
<footer><div class="wrap"><span>© 2026 {OWNER}</span><a href="{root}privacy/index.html">Privacy policy</a>
<a href="mailto:{CONTACT}">{CONTACT}</a><span>Built on <a href="https://github.com/Snd-R/Komelia">Komelia</a> by Snd-R</span></div></footer>
</body>
</html>
"""


def icon(paths):
    """A small line icon in the site's style: 24 by 24, drawn in the text color around it."""
    return (
        '<svg class="icon" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.8" '
        f'stroke-linecap="round" stroke-linejoin="round">{paths}</svg>'
    )


ICONS = {
    "read": icon('<path d="M12 6.5C10 5 7 4.5 3 5v13c4-.5 7 0 9 1.5 2-1.5 5-2 9-1.5V5c-4-.5-7 0-9 1.5zM12 6.5v13"/>'),
    "servers": icon('<rect x="3" y="4" width="18" height="7" rx="2"/><rect x="3" y="13" width="18" height="7" rx="2"/>'
                    '<path d="M7 7.5h.01M7 16.5h.01"/>'),
    "offline": icon('<path d="M12 4v10m-4-4 4 4 4-4M4 16v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2"/>'),
    "folder": icon('<path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/>'),
    "find": icon('<circle cx="11" cy="11" r="6"/><path d="m15.5 15.5 4.5 4.5"/>'),
    "look": icon('<path d="M12 3a9 9 0 1 0 0 18c1.1 0 2-.8 2-1.8 0-.5-.2-.9-.5-1.2s-.5-.7-.5-1.2c0-1 .8-1.8 1.8-1.8H17'
                 'a4 4 0 0 0 4-4c0-4.4-4-8-9-8z"/><path d="M7.5 11h.01M10 7.5h.01M14.5 7.5h.01"/>'),
    "phone": icon('<rect x="7" y="2.5" width="10" height="19" rx="2"/><path d="M11 18.5h2"/>'),
    "desktop": icon('<rect x="3" y="4" width="18" height="12" rx="2"/><path d="M8 20h8M12 16v4"/>'),
    "help": icon('<circle cx="12" cy="12" r="9"/><path d="M9.5 9.5a2.5 2.5 0 1 1 3.6 2.2c-.7.4-1.1.9-1.1 1.8M12 16.8h.01"/>'),
    "terminal": icon('<rect x="3" y="4" width="18" height="16" rx="2"/><path d="m7 9 3 3-3 3M12 15h5"/>'),
}

# The carousel's slides, in order: a caption, then one tablet picture or two phone pictures side by side (file in
# public/shots, width, height, what it shows). Tablet and phone slides take turns. The pictures come from the Play
# listing's screenshots (packaging/play/graphics/screenshots), scaled to 1280 x 800 and 432 x 960; every comic in
# them is in the public domain. Sign-in opens the show, Appearance follows, the two-page reader closes it (owner's
# choice). The sign-in picture comes from a screen-driver run (an empty form, nothing personal in it).
TABLET, PHONE = (1280, 800), (432, 960)
SLIDES = [
    ("Sign in to Komga or open a folder on your device.", [
        ("tablet-sign-in.jpg", TABLET, "Sign in to Komga on a tablet: server address, password or API key, and a way "
         "to add a local library instead")]),
    ("Themes, palettes and cover sizes, with a preview of your own books.", [
        ("tablet-appearance.jpg", TABLET, "Appearance settings on a tablet: themes, palettes and a preview of real "
         "covers")]),
    ("One long strip on a phone, read top to bottom, left to right or right to left.", [
        ("phone-reader.jpg", PHONE, "The reader on a phone in continuous mode: one page runs straight into the next"),
        ("phone-reader-settings.jpg", PHONE, "Reader settings on a phone: paged or continuous, reading direction, "
         "page spacing")]),
    ("Panels mode moves from one panel to the next. Turn it on in the reader.", [
        ("phone-panels.jpg", PHONE, "Panels mode on a phone: one panel of a comic page fills the width of the screen"),
        ("phone-panels-switch.jpg", PHONE, "Reader settings on a phone with Panels mode switched on")]),
    ("Home picks up where you left off, with the next books in the series.", [
        ("tablet-home.jpg", TABLET, "Home on a tablet: the book being read, the next books in its series, and shelves "
         "of covers")]),
    ("Home on a phone, and Accounts & libraries: every server and folder, each with its own name and color.", [
        ("phone-home.jpg", PHONE, "Home on a phone: the book being read and the next books in its series"),
        ("phone-libraries.jpg", PHONE, "Accounts and libraries on a phone: a Komga server and a folder on the device, "
         "each with its own name and color")]),
    ("Browse every series, each cover showing how many of its books you haven't opened.", [
        ("tablet-browse.jpg", TABLET, "Browse on a tablet: a grid of series covers with counts of books not yet "
         "opened, and an A to Z strip down the side")]),
    ("Choose which details to save for a series.", [
        ("phone-series.jpg", PHONE, "A series on a phone: its cover, a Continue button, a short summary and its "
         "books"),
        ("phone-find-details.jpg", PHONE, "Find details on a phone: a summary and publisher found on ComicVine, each "
         "ticked to take or left as it was")]),
    ("Each book's details, with how far you've read.", [
        ("tablet-book.jpg", TABLET, "A book's details on a tablet: cover, number, page count, release date, reading "
         "progress and tags")]),
    ("Two pages side by side on a tablet.", [
        ("tablet-reader.jpg", TABLET, "The reader on a tablet: two comic pages side by side")]),
]

PLAY = "https://play.google.com/store/apps/details?id=app.komalilly.garden"

HOME = """<section class="wrap hero">
<div>
<h1>Your comics, manga and <span>books</span></h1>
<p class="lead">Komalilly is a free, open source reader for the books on your device and on your <a href="https://komga.org">Komga</a> servers.
Browse them together and pick up where you left off.</p>
<div class="actions"><a class="get" href="{releases}">{github}<span><b>Download from GitHub</b>
<small id="get-os">Android, Windows and Linux</small></span></a>
<a class="also" href="{play}">{play_mark}Google Play</a></div>
<p class="options"><a href="#get">Android, Windows and Linux</a> <span aria-hidden="true">·</span>
<a href="guide/index.html">Read the guide</a></p>
</div>
<div class="devices">
<img class="tablet" src="shots/tablet-home.jpg" width="1280" height="800" alt="Komalilly Home on a tablet with a Continue button above shelves of comic covers">
<img class="phone" src="shots/phone-reader.jpg" width="432" height="960" alt="A comic in continuous mode on a phone">
</div>
</section>

<section class="band"><div class="wrap block tour">
<div class="story">
<h2>From shelf to page</h2>
<h3>{i_folder}<a href="guide/index.html#folder">Open a folder</a></h3>
<p>Give each series its own folder. Komalilly reads the files where they are. You don’t need a server or an account.
It opens CBZ, CBR, CB7, CBT, PDF and EPUB, and folders of pictures.</p>
<h3>{i_servers}<a href="guide/index.html#connect">Connect to Komga</a></h3>
<p>Have an address and a password? Sign in to one server or several. Download a series for a trip. Your place syncs when you reconnect.</p>
<h3>{i_read}<a href="guide/index.html#panels">Read one panel at a time</a></h3>
<p>On a small screen, try Panels mode. It follows the panels across each row, even in right-to-left manga. You can also scroll a long strip or read two pages side by side.</p>
</div>
<div>
<div class="carousel" id="shots" role="region" aria-roledescription="carousel" aria-label="Pictures of the app">
<div class="track" tabindex="0" role="group" aria-label="Screenshots. Use the left and right arrow keys to browse.">
{slides}
</div>
</div>
<p class="small center">The comics shown are in the public domain.</p>
</div>
</div></section>

<section class="wrap block downloads" id="get">
<div><h2>Get Komalilly</h2>
<p>It’s free on every platform. If anyone asks you to pay for it, it isn’t ours.</p>
<p class="small">The current version is {version}. The <a href="{releases}">downloads page</a> lists a SHA-256 sum for each file.
<a href="https://github.com/gatewaycd-git/komalilly">View the source on GitHub</a>.</p></div>
<div class="platforms">
<div><h3>{i_phone}Android</h3><p>Phones and tablets with Android 8.0 or later. Update from the same place you installed it.</p>
<div><a href="{play}">Google Play</a> or <a href="{releases}">APK</a></div></div>
<div><h3>{i_desktop}Windows</h3><p>Windows 10 or 11, 64-bit.</p><div><a href="{releases}">MSI installer</a></div></div>
<div><h3>{i_terminal}Linux</h3><p>64-bit Intel or AMD with OpenGL and glibc 2.36 or later.</p>
<div><a href="{releases}">.deb, .rpm, AppImage, .tar.gz or Flatpak</a></div></div>
</div></section>

<div class="wrap"><div class="closing">
<section><h2>Nothing collected</h2><p>No ads, tracking or analytics. Komalilly sends nothing to its makers.
The <a href="privacy/index.html">privacy policy</a> explains what goes to the servers and services you choose.</p></section>
<section><h2>Where it comes from</h2><p>Komalilly is a fork of <a href="https://github.com/Snd-R/Komelia">Komelia</a> 0.20.0 by
Snd-R, under the same Apache License 2.0. Neither Komelia nor Komga is affiliated with Komalilly or endorses it.</p></section>
</div></div>"""


def home_page():
    def picture(name, size, alt):
        return (f'<img src="shots/{name}" width="{size[0]}" height="{size[1]}" loading="lazy"\n'
                f'alt="{html.escape(alt)}">')

    slides = "\n".join(
        f'<figure class="slide"><div class="frame{" two" if len(pictures) > 1 else ""}">'
        + "".join(picture(*one) for one in pictures)
        + f'</div>\n<figcaption>{html.escape(caption, quote=False)}</figcaption></figure>'
        for caption, pictures in SLIDES
    )
    missing = [name for _, pictures in SLIDES for name, *_ in pictures if not (OUT / "shots" / name).is_file()]
    if missing:
        sys.exit(f"build.py: these carousel pictures are not in public/shots: {missing}; nothing was written.")
    filled = {
        "{slides}": slides,
        "{version}": GUIDE_VERSION,
        "{releases}": RELEASES,
        "{play}": PLAY,
        "{github}": GITHUB_MARK,
        "{play_mark}": PLAY_MARK,
        "{i_folder}": ICONS["folder"], "{i_servers}": ICONS["servers"], "{i_read}": ICONS["read"],
        "{i_phone}": ICONS["phone"],
        "{i_desktop}": ICONS["desktop"],
        "{i_terminal}": ICONS["terminal"],
    }
    body = HOME
    for key, value in filled.items():
        body = body.replace(key, value)
    left = re.findall(r"\{[a-z_]+\}", body)
    if left:
        sys.exit(f"build.py: the home page still has {left} unfilled; nothing was written.")
    return body


GUIDE = """<div class="wrap guide">
{signs}
<div class="guide-top"><h1>How to use Komalilly</h1>
<div class="ways">
<a class="way" href="#folder">{i_folder}Open a folder</a>
<a class="way" href="#connect">{i_servers}Sign in to Komga</a>
<a class="way" href="#help">{i_help}Fix a problem</a>
</div></div>
<div class="guide-in">
<div class="guide-side">
<!-- guide.js shows this and makes it search the page; without it the contents below lead to every answer. -->
<div class="find" id="guide-search" hidden><label for="q">Search this guide</label>
<input id="q" type="search" autocomplete="off" spellcheck="false" placeholder="password, folder, zoom">
<p class="small" id="found" role="status"></p><ol id="results"></ol>
<p class="small" id="not-there" hidden>Not there? Try one word, such as password, or
<a class="to-all" href="#contents">look through the contents</a>.</p></div>
<nav class="contents" id="contents" aria-labelledby="contents-t"><h2 id="contents-t">Contents</h2>
{contents}
</nav></div>
<div class="answers" id="answers" tabindex="-1">
<p class="small">New in {version} · <a href="#panels">Panels mode</a> and <a href="#sign-in-page">extra sign-in pages</a><br>
<a href="#reference">Formats, keys and defaults</a></p>
{answers}
</div></div></div>"""

# The app's version the guide was checked against: look through guide.md before raising it.
GUIDE_VERSION = "1.2"


def picture_sizes():
    """The pictures in public/shots and their sizes, as SLIDES gives them."""
    return {name: size for _, pictures in SLIDES for name, size, _ in pictures if (OUT / "shots" / name).is_file()}


def guide_page(mark):
    guide = Guide((HERE / "guide.md").read_text(encoding="utf-8"), app_names(REPO / STRINGS), mark, picture_sizes())
    # The guide's top-level sections are the topics. Keep a return link between them on small screens.
    back = '<a class="to-contents" href="#contents">Back to contents</a>'
    answers = guide.answers().replace('\n<section class="part"', f'\n{back}<section class="part"') + back
    filled = {"{signs}": guide.signs(), "{i_folder}": ICONS["folder"], "{i_servers}": ICONS["servers"],
              "{i_help}": ICONS["help"], "{version}": GUIDE_VERSION, "{contents}": guide.contents(),
              "{answers}": answers}
    body = GUIDE
    for key, value in filled.items():
        body = body.replace(key, value)
    return body


def main():
    policy = (REPO / "PRIVACY_POLICY.MD").read_text(encoding="utf-8")
    if not policy.lstrip().startswith("# "):
        sys.exit("PRIVACY_POLICY.MD should start with its '# ' title; nothing was written.")
    mark = (HERE / "mark.svg").read_text(encoding="utf-8").strip()
    home = home_page()
    try:
        guide = guide_page(mark)
    except (GuideError, OSError) as wrong:
        sys.exit(f"build.py: the guide can't be built: {wrong}; nothing was written.")
    pages = {
        OUT / "index.html": page(
            "Komalilly: a reader for comics, manga and books", "index.html", home,
            "Komalilly reads Komga libraries, downloads for offline reading, and local folders of comics, manga and books.",
            "",
            # get-os.js names the package for the visitor's system under the download button; carousel.js moves the
            # pictures. Without them the button still says which systems there are, and the pictures still swipe.
            '<script src="get-os.js" defer></script>\n<script src="carousel.js" defer></script>\n',
        ),
        OUT / "guide" / "index.html": page(
            "How to use Komalilly: the guide", "guide/index.html", guide,
            "How to read comics and books with Komalilly: from a folder or a Komga server, offline, and what to do when "
            "something isn't working.",
            "../",
            # guide.js searches the guide and opens the contents where you are. Without it everything is still there.
            '<script src="../guide.js" defer></script>\n',
            '<a class="skip" href="#answers">Skip to the answers</a>',
        ),
        OUT / "privacy" / "index.html": page(
            "Komalilly privacy policy", "privacy/index.html", f'<div class="wrap page"><article class="doc">\n{markdown(policy)}\n</article></div>',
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
