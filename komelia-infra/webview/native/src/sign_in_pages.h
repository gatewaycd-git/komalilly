// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
#ifndef KOMELIA_SIGN_IN_PAGES_H
#define KOMELIA_SIGN_IN_PAGES_H

#include <jni.h>
#include "komelia_webview.h"

// the same numbers as in PageListener.kt
typedef enum {
    PAGE_MAY_OPEN = 0,
    PAGE_OPENED = 1,
    PAGE_SHOWN = 2,
    PAGE_EMPTY = 3,
    PAGE_FAILED = 4,
    PAGE_CERTIFICATE_REFUSED = 5,
} page_event;

// counted: an answer of the browser's can still come when the page is being closed
typedef struct {
    int uses;
    JavaVM *jvm;
    jobject object;
    jmethodID page;
    jmethodID cookies;
} page_listener;

page_listener *page_listener_use(page_listener *listener);

void page_listener_leave(page_listener *listener);

// whether to go on; the answer counts for PAGE_MAY_OPEN only
int page_listener_tell(page_listener *listener, page_event event, const char *address);

// "a=1; b=2"
void page_listener_cookies(page_listener *listener, int request, const char *line);

typedef struct {
    char *host;
    int is_secure;
    char *name;
    char *value;
} page_cookie;

// What each system does, in the browser's own thread. The browser starts with these cookies and no others.
void komelia_pages_open(komelia_webview_t webview, page_listener *listener, const char *address,
                        const page_cookie *cookies, int count);

void komelia_pages_load(komelia_webview_t webview, const char *address);

void komelia_pages_read_cookies(komelia_webview_t webview, page_listener *listener, int request, const char *address);

void komelia_pages_forget(komelia_webview_t webview, char **origins, int count);

#endif //KOMELIA_SIGN_IN_PAGES_H
