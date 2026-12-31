# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
# Makes the body of komalilly.app/guide/ from guide.md; build.py calls it. The contents list, the search words and the
# links all come from the text, and anything that doesn't fit stops the build with the line that is wrong.
#
# How guide.md is written:
#   ## Topic {#id}            a part of the guide; {#id list} begins it with a list of its questions, {#id open} shows
#                             its "More detail" as part of the answer, not folded away
#   ### Question {#id}        one question; its id is the end of its address (/guide/#id), so don't change it later
#   words: a b c              right under a question: other words people may search for; not shown
#   phrases: a b, c d         under that, if wanted: what is typed holds one of these? Then this question comes first
#   +++ ... +++               "More detail", folded away
#   ! text                    a note in a frame
#   ![what it shows](x.jpg)   a picture from public/shots; (x.jpg not on phones) leaves it out on a narrow screen
#   - item, 1. step, | a table |, ``` a drawing of folders ```
#   [[Sign in]]               a button or setting, exactly as the app names it: checked against the app's strings.xml
#   <<Esc>>                   a key
#   {sign:download}           one of the app's icons (SIGNS below)
#   **bold**, `code`, [link](#id or address)
import html
import re
import xml.etree.ElementTree as ET
from collections import namedtuple

STRINGS = "komelia-ui/src/commonMain/composeResources/values/strings.xml"

# The app's icons: Material icons (Apache License 2.0) as the app uses them, and its own lily bud.
SIGNS = {
    "download": ("Download", "M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2H5z"),
    "more": ("three dots", "M12 8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2"
             "-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z"),
    "device": ("tablet", "M18 0H6C4.34 0 3 1.34 3 3v18c0 1.66 1.34 3 3 3h12c1.66 0 3-1.34 3-3V3c0-1.66-1.34-3-3-3zm-4 22"
               "h-4v-1h4v1zm5.25-3H4.75V3h14.5v16z"),
    "cloud": ("cloud", "M19.35 10.04C18.67 6.59 15.64 4 12 4 9.11 4 6.6 5.64 5.35 8.04 2.34 8.36 0 10.91 0 14c0 3.31 2.69"
              " 6 6 6h13c2.76 0 5-2.24 5-5 0-2.64-2.05-4.78-4.65-4.96z"),
    "settings": ("gear", "M19.14 12.94c.04-.3.06-.61.06-.94 0-.32-.02-.64-.07-.94l2.03-1.58c.18-.14.23-.41.12-.61l-1.92-3"
                 ".32c-.12-.22-.37-.29-.59-.22l-2.39.96c-.5-.38-1.03-.7-1.62-.94l-.36-2.54c-.04-.24-.24-.41-.48-.41h-3.8"
                 "4c-.24 0-.43.17-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96c-.22-.08-.47 0-.59.22L2.74 8.87c-.1"
                 "2.21-.08.47.12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58c-.18.14-.23.41-.12.61l1.92 3."
                 "32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-"
                 ".41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32c.12-.22.07-.47-.12-.61l-2"
                 ".01-1.58zM12 15.6c-1.98 0-3.6-1.62-3.6-3.6s1.62-3.6 3.6-3.6 3.6 1.62 3.6 3.6-1.62 3.6-3.6 3.6z"),
    "find": ("lines and a magnifying glass", "M7 9H2V7h5v2zm0 3H2v2h5v-2zm13.59 7l-3.83-3.83c-.8.52-1.74.83-2.76.83-2.76 0-5-2.24-5-5"
             "s2.24-5 5-5 5 2.24 5 5c0 1.02-.31 1.96-.83 2.75L22 17.59 20.59 19zM17 11c0-1.65-1.35-3-3-3s-3 1.35-3 3 1.35 3 "
             "3 3 3-1.35 3-3zM2 19h10v-2H2v2z"),
    "bud": ("flower bud", None),  # drawn from mark.svg
}

Question = namedtuple("Question", "id title words phrases body")
Topic = namedtuple("Topic", "id title questions flag")


class GuideError(Exception):
    """Something in guide.md that can't be built, said in words for whoever is writing it."""


def app_names(path):
    """Every text of the app, as it shows it."""
    names = set()
    for node in ET.parse(path).getroot().iter():
        if node.tag in ("string", "item") and node.text:
            names.add(node.text.replace("\\'", "'").replace('\\"', '"').strip())
    return names


class Guide:
    """guide.md read into topics and questions, and turned into the page's body."""

    def __init__(self, source, names, mark, pictures):
        """names: the app's texts; mark: the lily bud's drawing (mark.svg); pictures: {file: (width, height)}."""
        self.names, self.mark, self.pictures = names, mark, pictures
        self.quoted = set()
        self.topics = self.read(source)
        self.check_ids(source)

    # ---- reading

    def read(self, source):
        source = re.sub(r"<!--.*?-->", "", source, flags=re.S)
        topics = []
        for part in re.split(r"^## ", source, flags=re.M)[1:]:
            heading, *questions = re.split(r"^### ", part, flags=re.M)
            title, ident, flag = self.title(heading.strip())
            topics.append(Topic(ident, title, [self.question(q) for q in questions], flag))
        if not topics:
            raise GuideError("guide.md has no '## Topic {#id}' in it")
        return topics

    def title(self, line):
        found = re.fullmatch(r"(.+?) \{#([a-z0-9-]+)( list| open)?\}", line)
        if not found:
            raise GuideError(f"this heading has no {{#id}}, or there is text between a topic and its questions: {line!r}")
        return found[1], found[2], (found[3] or "").strip()

    def question(self, text):
        heading, _, rest = text.partition("\n")
        title, ident, _ = self.title(heading.strip())
        found = re.match(r"\s*words: (.+)\n", rest)
        if not found:
            raise GuideError(f"the question {title!r} has no 'words:' line under it")
        body = rest[found.end():]
        phrases = re.match(r"phrases: (.+)\n", body)
        return Question(ident, title, found[1].strip(), phrases[1].strip() if phrases else "",
                        body[phrases.end():] if phrases else body)

    def check_ids(self, source):
        ids = [t.id for t in self.topics] + [q.id for t in self.topics for q in t.questions]
        twice = {i for i in ids if ids.count(i) > 1}
        if twice:
            raise GuideError(f"used for more than one heading: {sorted(twice)}")
        dead = {link for link in re.findall(r"\]\(#([^)]+)\)", source) if link not in ids}
        if dead:
            raise GuideError(f"linked to, but there is no such question: {sorted(dead)}")

    # ---- writing

    def inline(self, text):
        kept = []

        def keep(markup):
            kept.append(markup)
            return f"\x00{len(kept) - 1}\x00"

        def ui(found):
            if found[1] not in self.names:
                raise GuideError(f"the app has no text [[{found[1]}]] (looked in {STRINGS})")
            self.quoted.add(found[1])
            return keep(f"<b>{html.escape(found[1], quote=False)}</b>")

        def sign(found):
            if found[1] not in SIGNS:
                raise GuideError(f"there is no sign {{sign:{found[1]}}}")
            label = SIGNS[found[1]][0]
            return keep(f'<svg class="sign" role="img" aria-label="{label}"><use href="#sign-{found[1]}"/></svg>')

        # code first: a backslash in it is one, as in a Windows path
        text = re.sub(r"`([^`]+)`", lambda m: keep(f"<code>{html.escape(m[1])}</code>"), text)
        text = re.sub(r"\\(.)", lambda m: keep(html.escape(m[1])), text)
        text = re.sub(r"<<(.+?)>>", lambda m: keep(f"<kbd>{html.escape(m[1])}</kbd>"), text)
        text = re.sub(r"\[\[(.+?)\]\]", ui, text)
        text = re.sub(r"\{sign:([a-z]+)\}", sign, text)
        text = html.escape(text, quote=False)
        text = re.sub(r"\*\*(.+?)\*\*", r"<b>\1</b>", text)
        text = re.sub(r"\[([^\]]+)\]\(([^)\s]+)\)", r'<a href="\2">\1</a>', text)
        while "\x00" in text:  # a key or a button can be inside a bold part
            text = re.sub("\x00(\\d+)\x00", lambda m: kept[int(m[1])], text)
        return text

    def picture(self, alt, name):
        name, _, where = name.partition(" ")
        if where not in ("", "not on phones"):
            raise GuideError(f"after the picture's name only 'not on phones' can stand, not {where!r}")
        if name not in self.pictures:
            raise GuideError(f"the picture {name} is not in public/shots, or its size isn't known")
        width, height = self.pictures[name]
        kind = ("tall" if height > width else "wide") + (" not-on-phones" if where else "")
        return (f'<img class="shot {kind}" src="../shots/{name}" width="{width}" height="{height}" loading="lazy"\n'
                f'alt="{html.escape(alt)}">')

    def table(self, rows):
        cells = [[self.inline(c.strip()) for c in row.strip().strip("|").split("|")] for row in rows]
        if any(len(row) != len(cells[0]) for row in cells):
            raise GuideError(f"this table's rows don't all have as many columns: {rows[0]}")
        head = "".join(f'<th scope="col">{c}</th>' for c in cells[0])
        body = "".join("<tr>" + "".join(f"<td>{c}</td>" for c in row) + "</tr>\n" for row in cells[2:])
        return f"<table><thead><tr>{head}</tr></thead>\n<tbody>{body}</tbody></table>"

    def blocks(self, text):
        """Paragraphs, lists, steps, tables, notes, pictures and folder drawings: a blank line ends each."""
        out = []
        pieces = re.split(r"(^```\n.*?^```$)", text, flags=re.M | re.S)
        for piece in pieces:
            if piece.startswith("```"):
                out.append(f"<pre>{html.escape(piece[4:-4])}</pre>")
                continue
            for block in re.split(r"\n\s*\n", piece.strip()):
                if block:
                    out.append(self.block(block.split("\n")))
        return "\n".join(out)

    def block(self, lines):
        def marked(pattern):
            return all(re.match(pattern, line) for line in lines)

        picture = re.fullmatch(r"!\[(.+)\]\((.+)\)", lines[0])
        if picture:
            return self.picture(picture[1], picture[2])
        if marked(r"- "):
            return "<ul>" + "".join(f"<li>{self.inline(line[2:])}</li>" for line in lines) + "</ul>"
        if marked(r"\d+\. "):
            return "<ol>" + "".join(f"<li>{self.inline(line.split('. ', 1)[1])}</li>" for line in lines) + "</ol>"
        if marked(r"\|"):
            return self.table(lines)
        if lines[0].startswith("! "):
            return f'<p class="note">{self.inline(" ".join(lines)[2:])}</p>'
        odd = [line for line in lines if re.match(r"(- |\d+\. |\||!|#|\+\+\+)", line)]
        if odd:
            raise GuideError(f"a blank line is missing before or after: {odd[0]!r}")
        return f"<p>{self.inline(' '.join(lines))}</p>"

    def answer(self, question, is_open):
        parts = re.split(r"^\+\+\+$", question.body, flags=re.M)
        if len(parts) not in (1, 3) or (len(parts) == 3 and parts[2].strip()):
            raise GuideError(f"{question.title!r}: '+++' opens and closes one 'More detail', at the end of the answer")
        out = self.blocks(parts[0])
        if len(parts) == 3 and is_open:
            out += "\n" + self.blocks(parts[1])
        elif len(parts) == 3:
            about = f'<span class="unseen">: {html.escape(question.title)}</span>'
            out += f'\n<details class="more"><summary>More detail{about}</summary>\n{self.blocks(parts[1])}\n</details>'
        return out

    def signs(self):
        """The icons, once; each place that shows one points here."""
        bud = "".join(re.findall(r'<path fill="var\(--bg\)"[^>]*/>', self.mark)).replace("var(--bg)", "currentColor")
        if not bud:
            raise GuideError("mark.svg no longer has the lily bud's paths (fill var(--bg)) the sign is made from")
        symbols = "".join(
            f'<symbol id="sign-{key}" viewBox="0 0 24 24"><path fill="currentColor" d="{path}"/></symbol>'
            for key, (_, path) in SIGNS.items() if path
        )
        return (f'<svg class="signs" aria-hidden="true">{symbols}'
                f'<symbol id="sign-bud" viewBox="0 0 135.47 135.47">{bud}</symbol></svg>')

    def links(self, topic):
        return "".join(
            f'<li><a href="#{q.id}">{html.escape(q.title, quote=False)}</a></li>' for q in topic.questions
        )

    def contents(self):
        return "\n".join(
            f'<details class="topic"><summary>{html.escape(t.title)}</summary><ul>'
            + self.links(t) + "</ul></details>"
            for t in self.topics
        )

    def answers(self):
        out = []
        for topic in self.topics:
            out.append(f'<section class="part" id="{topic.id}" aria-labelledby="{topic.id}-t">'
                       f'<h2 id="{topic.id}-t">{html.escape(topic.title)}</h2>')
            if topic.flag == "list":
                out.append(f'<ul class="jump">{self.links(topic)}</ul>')
            for q in topic.questions:
                title = html.escape(q.title, quote=False)
                phrases = f' data-phrases="{html.escape(q.phrases)}"' if q.phrases else ""
                out.append(f'<section class="q" id="{q.id}" data-words="{html.escape(q.words)}"{phrases}>'
                           f'<h3>{title}&nbsp;<a class="here" href="#{q.id}" aria-label="Link to: {html.escape(q.title)}">#</a>'
                           f"</h3>\n{self.answer(q, topic.flag == 'open')}\n</section>")
            out.append("</section>")
        return "\n".join(out)
