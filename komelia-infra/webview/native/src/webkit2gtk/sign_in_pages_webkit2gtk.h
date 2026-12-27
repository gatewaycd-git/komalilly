// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
#ifndef SIGN_IN_PAGES_WEBKIT2GTK_H
#define SIGN_IN_PAGES_WEBKIT2GTK_H

#include <gtk/gtk.h>
#include "../sign_in_pages.h"

// the window in the app's that the page is in
GtkWidget *komelia_webview_get_toplevel(komelia_webview_t webview);

// the browser that is shown in that window: the one for sign-in pages, or else the books'
GtkWidget *komelia_pages_view_or(GtkWidget *toplevel, GtkWidget *books);

// before the window goes: the browser for sign-in pages is gone, and the books' is back in its place
void komelia_pages_end(GtkWidget *toplevel);

#endif //SIGN_IN_PAGES_WEBKIT2GTK_H
