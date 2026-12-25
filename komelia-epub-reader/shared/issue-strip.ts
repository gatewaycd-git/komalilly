// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
/*
 * The covers of the books before and after the one that is read, under the bar of both readers for EPUB books. The app
 * has the same strip in its reader for books of pictures (IssueStrip.kt) and sends the list, the covers and the words;
 * see EpubIssues.kt. Small at first: the first touch only makes it grow, so nobody jumps by accident. Then a tap picks
 * a cover, which gets an Open button.
 */

export interface StripIssue {
  id: string;
  /** "#5" */
  number: string;
  /** "Page 4 of 36" */
  state: string;
  /** "Open #5" */
  open: string;
  /** The part that is read, 0 to 1. */
  part: number;
  isRead: boolean;
  isDownloaded: boolean;
}

export interface StripContent {
  current: string;
  /** None when there is nothing to jump to. */
  issues: StripIssue[];
  /** They couldn't be asked for. */
  isFailed: boolean;
  words: {slider: string, failed: string, retry: string};
  /** The app's: the accent for places and what is picked, the main colour of buttons and what is written on them. */
  colors: {accent: string, primary: string, onPrimary: string} | null;
}

/** What the app's side answers, by the names both pages know it by. Not there in an older app. */
export interface StripWindow {
  issueStrip?: () => Promise<{result: StripContent | null}>;
  issueCover?: (id: string) => Promise<{result: string | null}>;
  issueOpen?: (id: string) => Promise<unknown>;
}

const SMALL_COVER = 42;
const GROWN_COVER = 116;
const LEAST_COVER = 48;
const HIGHER_THAN_WIDE = 4 / 3;
/** The lines under a cover and the space around it. */
const UNDER_COVERS = 67;
const SLIDER = 42;
/** The bars above and below, which the grown strip leaves free. */
const OTHER_CONTROLS = 124;
const MANY = 40;
const GROWS_IN = 200;
const SHRINKS_AFTER = 5000;
/** A mouse that moves less than this while its button is down has clicked. */
const DRAGGED = 5;

const STYLE = `
:host{all:initial;display:block;writing-mode:horizontal-tb;color:inherit;font-family:inherit;--cover:${SMALL_COVER}px;
  --accent:#e29aab;--primary:#3f7658;--on-primary:#fff}
:host([hidden]){display:none}
.strip{position:relative;box-sizing:border-box;height:calc(var(--cover)*${HIGHER_THAN_WIDE} + 15px);overflow:hidden;
  border-bottom:1px solid color-mix(in srgb,currentColor 22%,transparent);
  transition:height ${GROWS_IN}ms ease-out;user-select:none;-webkit-user-select:none;-webkit-tap-highlight-color:transparent}
.grown.strip{height:calc(var(--cover)*${HIGHER_THAN_WIDE} + ${UNDER_COVERS}px);box-shadow:0 8px 20px #0006}
.grown.many.strip{height:calc(var(--cover)*${HIGHER_THAN_WIDE} + ${UNDER_COVERS + SLIDER}px)}
.run{display:flex;gap:7px;align-items:flex-start;padding:7px calc(50% - var(--cover)/2);overflow-x:auto;overflow-y:hidden;
  scrollbar-width:none;overscroll-behavior-x:contain;touch-action:pan-x;cursor:pointer}
.run::-webkit-scrollbar{display:none}.dragged .run{cursor:grabbing}.grown .run{gap:12px}
.issue{all:unset;box-sizing:border-box;flex:none;width:var(--cover);position:relative;text-align:center;
  transition:width ${GROWS_IN}ms ease-out}
.issue:focus-visible .cover{outline:3px solid var(--primary);outline-offset:3px}
.cover{display:block;position:relative;aspect-ratio:3/4;border-radius:5px;overflow:hidden;
  background:color-mix(in srgb,currentColor 18%,transparent)}
.plain{position:absolute;inset:0;display:flex;align-items:center;justify-content:center;overflow:hidden;font-size:13px;
  font-weight:500;white-space:nowrap}.grown .plain{font-size:24px;padding-bottom:20px}
.cover img{display:block;position:relative;width:100%;height:100%;object-fit:cover;pointer-events:none}
.read .cover img{opacity:.45}
.now .cover{box-shadow:0 0 0 2.5px var(--primary)}.picked .cover{box-shadow:0 0 0 3.5px var(--accent)}
.part{position:absolute;left:0;bottom:0;height:3px;background:var(--accent)}.grown .part{height:6px}
.mark{display:none;position:absolute;top:5px;box-sizing:border-box;width:24px;height:24px;padding:4px;border-radius:50%;
  fill:#fff;background:#000c;left:5px}
.mark.done{left:auto;right:5px;fill:var(--on-primary);background:var(--primary)}
.number,.state{display:none;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;font-size:15px;line-height:20px;
  font-weight:500;margin-top:6px}
.state{font-size:13px;line-height:17px;font-weight:400;margin:0;opacity:.8}
.grown .number,.grown .state,.grown .mark{display:block}
.open{display:none;position:absolute;left:6px;right:6px;bottom:8px;box-sizing:border-box;padding:10px 4px;
  border-radius:99px;font-size:15px;line-height:18px;font-weight:500;white-space:nowrap;overflow:hidden;
  text-overflow:ellipsis;color:var(--on-primary);background:var(--primary)}
.picked .open{display:block}
.along{display:none;align-items:center;gap:10px;height:${SLIDER}px;padding:0 18px;font-size:13px;font-weight:500}
.grown.many .along{display:flex}.along span{min-width:44px}
.along input{flex:1;min-width:0;height:24px;margin:0;accent-color:var(--primary)}
.failed{display:flex;align-items:center;justify-content:center;flex-wrap:wrap;gap:4px 12px;padding:4px 12px;font-size:14px}
.failed button{all:unset;padding:10px 12px;font-weight:500;color:var(--primary);cursor:pointer}
.failed button:focus-visible{outline:2px solid}
[hidden]{display:none!important}
@media(prefers-reduced-motion:reduce){.strip,.issue{transition:none}}
`;
const DOWNLOADED = 'M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2z';
const DONE = 'M9 16.2 4.8 12l-1.4 1.4L9 19 21 7l-1.4-1.4z';

export class IssueStrip {
  /** Goes under the reader's bar, into something with that one's background and colour. */
  readonly element = document.createElement('div');

  private readonly strip = make('div', 'strip');
  private readonly run = make('div', 'run');
  private readonly along = make('div', 'along');
  private readonly alongNumber = make('span');
  private readonly slider = make('input');
  private readonly failure = make('div', 'failed');
  private content: StripContent | undefined;
  private shown = '';
  private picked: string | undefined;
  private isRightToLeft = false;
  private isOpening = false;
  private shrinking: ReturnType<typeof setTimeout> | undefined;
  private holding = 0;
  private readonly covers = new Map<string, Promise<string | null>>();
  private readonly onScreen: IntersectionObserver;

  private grewByThisTouch = false;
  private isTouched = false;
  private mouse: {from: number, scroll: number, isDragged: boolean} | undefined;

  constructor(private readonly app: StripWindow = window as unknown as StripWindow) {
    this.element.className = 'issue-strip';
    this.element.hidden = true;
    const root = this.element.attachShadow({mode: 'open'});
    const style = make('style');
    style.textContent = STYLE;
    this.slider.type = 'range';
    this.slider.min = '0';
    this.along.append(this.alongNumber, this.slider);
    this.strip.append(this.run, this.along);
    this.failure.hidden = this.strip.hidden = true;
    root.append(style, this.strip, this.failure);
    this.onScreen = new IntersectionObserver((seen) => {
      for (const {isIntersecting, target} of seen) if (isIntersecting) this.showCover(target as HTMLElement);
    }, {root: this.run, rootMargin: '0px 300px'});
    this.listen();
  }

  get isGrown(): boolean {
    return this.strip.classList.contains('grown');
  }

  /** The bar is on screen, and the strip with it. [isRightToLeft]: the book is, and the strip goes the same way. */
  async show(isRightToLeft = false) {
    this.shrink();
    if (isRightToLeft !== this.isRightToLeft) {
      this.isRightToLeft = isRightToLeft;
      this.shown = '';
    }
    if (this.content) this.fill(this.content);
    if (!this.app.issueStrip) return;
    try {
      const {result} = await this.app.issueStrip();
      if (result) this.fill(result);
    } catch (e) {
      // the app tells of a list it couldn't get by isFailed; without an answer the book can still be read
      console.warn('no list of the other books', e);
    }
  }

  /** Small again, with the book that is read in the middle. False when it was. */
  shrink(): boolean {
    clearTimeout(this.shrinking);
    this.pick(undefined);
    if (!this.isGrown) return false;
    this.strip.classList.remove('grown');
    this.element.style.removeProperty('--cover');
    (this.element.shadowRoot?.activeElement as HTMLElement | null)?.blur();
    this.hold(this.currentIndex, this.run.clientWidth / 2);
    return true;
  }

  /** The arrows move the grown strip by a cover; Enter picks the one in the middle, and then opens it. */
  onKey(event: KeyboardEvent): boolean {
    if (!this.isGrown || event.altKey || event.ctrlKey || event.metaKey) return false;
    const isOnSlider = this.element.shadowRoot?.activeElement === this.slider;
    const step = {ArrowRight: 1, ArrowLeft: -1, Enter: 0}[event.key];
    if (step === undefined || (isOnSlider && step !== 0)) return false;
    const middle = this.nearest(this.run.scrollLeft + this.run.clientWidth / 2);
    if (step === 0) {
      const id = this.items[middle]?.dataset.id;
      if (id && !event.repeat) this.onCover(id);
    } else {
      this.pick(undefined);
      this.centre(Math.min(this.items.length - 1, Math.max(0, middle + step)), true);
    }
    this.shrinkLater();
    return true;
  }

  private get items(): HTMLElement[] {
    return Array.from(this.run.children) as HTMLElement[];
  }

  private get currentIndex(): number {
    return Math.max(0, this.items.findIndex((it) => it.dataset.id === this.content?.current));
  }

  private fill(content: StripContent) {
    if (content.colors) {
      const {style} = this.element;
      style.setProperty('--accent', content.colors.accent);
      style.setProperty('--primary', content.colors.primary);
      style.setProperty('--on-primary', content.colors.onPrimary);
    }
    this.isOpening = false;
    this.fillFailure(content);
    this.strip.hidden = content.issues.length < 2;
    this.element.hidden = this.strip.hidden && this.failure.hidden;

    // the covers stay as they are when nothing changed: in the middle of a touch, for instance
    const now = JSON.stringify([content.current, content.issues]);
    if (now !== this.shown) {
      this.shown = now;
      this.content = content;
      this.onScreen.disconnect();
      const covers = content.issues.map((issue) => this.issue(issue, content));
      this.run.replaceChildren(...(this.isRightToLeft ? covers.reverse() : covers));
      this.strip.classList.toggle('many', covers.length > MANY);
      this.slider.max = String(covers.length - 1);
      this.slider.setAttribute('aria-label', content.words.slider);
      covers.forEach((it) => this.onScreen.observe(it));
    }
    if (!this.isGrown) this.hold(this.currentIndex, this.run.clientWidth / 2, 0);
  }

  private fillFailure({isFailed, words}: StripContent) {
    this.failure.hidden = !isFailed;
    if (!isFailed) return;
    const retry = make('button');
    retry.textContent = words.retry;
    retry.onclick = () => {
      retry.disabled = true;
      void this.show(this.isRightToLeft);
    };
    const text = make('span');
    text.setAttribute('role', 'status');
    text.textContent = words.failed;
    this.failure.replaceChildren(text, retry);
  }

  private issue(issue: StripIssue, {current}: StripContent): HTMLElement {
    const isNow = issue.id === current;
    const item = make('button', `issue${isNow ? ' now' : ''}${issue.isRead && !isNow ? ' read' : ''}`);
    item.dataset.id = issue.id;
    item.setAttribute('aria-label', `${issue.number}, ${issue.state}`);
    if (isNow) item.setAttribute('aria-current', 'true');
    const cover = make('span', 'cover');
    // until its picture is there, or for a book that has none
    const plain = make('span', 'plain');
    plain.textContent = issue.number;
    cover.append(plain);
    if (isNow || (!issue.isRead && issue.part > 0)) {
      const part = make('span', 'part');
      part.style.width = `${Math.min(100, Math.max(2, issue.part * 100))}%`;
      cover.append(part);
    }
    if (issue.isDownloaded) cover.append(mark(DOWNLOADED, 'mark'));
    if (issue.isRead && !isNow) cover.append(mark(DONE, 'mark done'));
    const open = make('span', 'open');
    open.textContent = issue.open;
    cover.append(open);
    const number = make('span', 'number');
    number.textContent = issue.number;
    const state = make('span', 'state');
    state.textContent = issue.state;
    item.append(cover, number, state);
    return item;
  }

  private async showCover(item: HTMLElement) {
    const id = item.dataset.id;
    if (!id || item.querySelector('img') || !this.app.issueCover) return;
    this.onScreen.unobserve(item);
    let asked = this.covers.get(id);
    if (!asked) {
      asked = this.app.issueCover(id).then(({result}) => result).catch(() => null);
      this.covers.set(id, asked);
    }
    const address = await asked;
    if (!address) {
      // asked for again when the strip is filled the next time
      this.covers.delete(id);
      return;
    }
    if (item.querySelector('img')) return;
    const picture = make('img');
    picture.alt = '';
    picture.draggable = false;
    picture.src = address;
    picture.onload = () => item.querySelector('.plain')?.remove();
    item.querySelector('.cover')?.prepend(picture);
  }

  /** [x]: what was touched, from the strip's left edge; it stays there. */
  private grow(x = this.run.clientWidth / 2) {
    if (!this.isGrown && this.items.length > 0) {
      const index = this.nearest(this.run.scrollLeft + x);
      const around = UNDER_COVERS + OTHER_CONTROLS + (this.items.length > MANY ? SLIDER : 0);
      const cover = Math.max(LEAST_COVER, Math.min(GROWN_COVER, (window.innerHeight - around) / HIGHER_THAN_WIDE));
      this.strip.classList.add('grown');
      this.element.style.setProperty('--cover', `${cover}px`);
      this.hold(index, x);
    }
    this.shrinkLater();
  }

  /** Keeps the middle of a cover at [x] while they change their size. */
  private hold(index: number, x: number, during = GROWS_IN + 30) {
    const mine = ++this.holding;
    const start = performance.now();
    const step = (now: number) => {
      const item = this.items[index];
      if (!item || mine !== this.holding) return;
      this.run.scrollLeft = middleOf(item) - x;
      if (now - start < during) requestAnimationFrame(step);
    };
    step(start);
  }

  private centre(index: number, isSmooth: boolean) {
    const item = this.items[index];
    this.holding++;
    const left = item ? middleOf(item) - this.run.clientWidth / 2 : 0;
    this.run.scrollTo({left, behavior: isSmooth ? 'smooth' : 'instant'});
  }

  private nearest(x: number): number {
    let best = 0;
    let least = Infinity;
    this.items.forEach((item, index) => {
      const distance = Math.abs(middleOf(item) - x);
      if (distance < least) [best, least] = [index, distance];
    });
    return best;
  }

  private shrinkLater() {
    clearTimeout(this.shrinking);
    if (this.isGrown && !this.isTouched) this.shrinking = setTimeout(() => this.shrink(), SHRINKS_AFTER);
  }

  private onCover(id: string) {
    if (!this.isGrown) {
      const item = this.items.find((it) => it.dataset.id === id);
      this.grow(item && middleOf(item) - this.run.scrollLeft);
    } else if (id === this.content?.current) this.shrink();
    else if (id !== this.picked) this.pick(id);
    else this.open(id);
  }

  private pick(id: string | undefined) {
    this.picked = id;
    for (const item of this.items) {
      const isPicked = item.dataset.id === id;
      item.classList.toggle('picked', isPicked);
      if (isPicked) this.showWhole(item);
    }
  }

  /** It stays under the finger, unless a part of it is beyond the edge. */
  private showWhole(item: HTMLElement) {
    const margin = 14;
    const left = item.offsetLeft - margin - this.run.scrollLeft;
    const right = item.offsetLeft + item.offsetWidth + margin - this.run.scrollLeft - this.run.clientWidth;
    if (left < 0 || right > 0) this.run.scrollBy({left: left < 0 ? left : right, behavior: 'smooth'});
  }

  private open(id: string) {
    if (this.isOpening) return;
    this.isOpening = true;
    this.shrink();
    this.app.issueOpen?.(id).catch((e) => {
      this.isOpening = false;
      console.warn('the other book was not opened', e);
    });
  }

  private listen() {
    const {run, slider, strip} = this;
    const at = (event: MouseEvent) => event.clientX - run.getBoundingClientRect().left;
    run.addEventListener('pointerdown', (event) => {
      this.isTouched = true;
      this.grewByThisTouch = !this.isGrown;
      this.grow(at(event));
      // a finger scrolls it as any other list; a mouse drags it here
      if (event.pointerType !== 'mouse' || event.button !== 0) return;
      this.mouse = {from: event.clientX, scroll: run.scrollLeft, isDragged: false};
    });
    // not on the strip alone: the mouse may leave it with its button down
    window.addEventListener('pointermove', (event) => this.drag(event));
    for (const end of ['pointerup', 'pointercancel']) window.addEventListener(end, () => {
      if (!this.isTouched) return;
      this.isTouched = false;
      strip.classList.remove('dragged');
      this.shrinkLater();
    });
    run.addEventListener('click', (event) => {
      const isDragged = this.mouse?.isDragged ?? false;
      this.mouse = undefined;
      // no detail: by a key or a screen reader, not by a touch
      const grew = this.grewByThisTouch && event.detail > 0;
      this.grewByThisTouch = false;
      const id = (event.target as Element).closest<HTMLElement>('.issue')?.dataset.id;
      if (id && !isDragged && !grew) this.onCover(id);
      this.shrinkLater();
    });
    run.addEventListener('wheel', (event) => {
      event.preventDefault();
      if (!this.isGrown) return this.grow(at(event));
      this.holding++;
      run.scrollLeft += event.deltaX + event.deltaY;
      this.shrinkLater();
    }, {passive: false});
    run.addEventListener('scroll', () => {
      const middle = this.nearest(run.scrollLeft + run.clientWidth / 2);
      this.alongNumber.textContent = this.numberAt(middle);
      if (this.element.shadowRoot?.activeElement !== slider) slider.value = String(middle);
      this.shrinkLater();
    });
    slider.addEventListener('input', () => {
      this.pick(undefined);
      this.centre(Number(slider.value), false);
      this.shrinkLater();
    });
    slider.addEventListener('change', () => slider.blur());
    new ResizeObserver(() => {
      if (!this.isGrown) this.hold(this.currentIndex, run.clientWidth / 2, 0);
    }).observe(strip);
  }

  private numberAt(index: number): string {
    return this.items[index]?.querySelector('.number')?.textContent ?? '';
  }

  private drag(event: PointerEvent) {
    const {mouse} = this;
    if (!mouse || !this.isTouched) return;
    if (!mouse.isDragged) {
      if (Math.abs(event.clientX - mouse.from) <= DRAGGED) return;
      this.holding++;
      Object.assign(mouse, {isDragged: true, from: event.clientX, scroll: this.run.scrollLeft});
      this.strip.classList.add('dragged');
    }
    this.run.scrollLeft = mouse.scroll - (event.clientX - mouse.from);
  }
}

function make<K extends keyof HTMLElementTagNameMap>(tag: K, name = ''): HTMLElementTagNameMap[K] {
  const element = document.createElement(tag);
  if (name) element.className = name;
  return element;
}

function mark(path: string, name: string): SVGElement {
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  svg.setAttribute('viewBox', '0 0 24 24');
  svg.setAttribute('class', name);
  const drawn = document.createElementNS('http://www.w3.org/2000/svg', 'path');
  drawn.setAttribute('d', path);
  svg.append(drawn);
  return svg;
}

function middleOf(item: HTMLElement): number {
  return item.offsetLeft + item.offsetWidth / 2;
}
