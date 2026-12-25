// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
#ifndef WEBVIEW2_WINDOW_H
#define WEBVIEW2_WINDOW_H

#include "webview/webview.h"
#include <windows.h>

typedef struct window_ {
    HWND native_window;
    webview_t webview;
} *window_t;


window_t create_webview_window();

// fork: a window no page came into, or came out of again
void discard_webview_window(window_t window);

#endif //WEBVIEW2_WINDOW_H
