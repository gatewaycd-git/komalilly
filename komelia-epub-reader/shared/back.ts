// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
/**
 * Back on Android, and Escape while the app and not the page has the keyboard. The app can't call the page, so the page
 * keeps a question open with it, which is answered when one of them is pressed (BackInPage.kt). [onBack] closes what is
 * open in the page, or has the book closed. The app closes the book itself when the page doesn't ask again.
 */
export async function listenForBack(onBack: () => void) {
  const app = window as unknown as {nextBack?: () => Promise<unknown>};
  while (app.nextBack) {
    try {
      await app.nextBack();
    } catch {
      return;
    }
    onBack();
  }
}

/** What the page's own handlers do with the key; whether one of them did anything. */
export function pressEscape(): boolean {
  const key = new KeyboardEvent('keydown', {key: 'Escape', code: 'Escape', bubbles: true, cancelable: true});
  return !document.body.dispatchEvent(key);
}
