// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
// The books' browser, for once without the app's files: it goes where the page goes. It has one profile for everything, so
// what a sign-in service left there is taken out before and after.
#include "../sign_in_pages.h"

#include <glib.h>
#include <WebView2.h>
#include <webview/webview.h>
#include <windows.h>
#include "win32_strings.h"

// One type for all of WebView2's handlers: they differ in what Invoke is given
typedef struct {
    const void *vtbl;
    LONG uses;
    page_listener *listener;
    char *address;
    int request;
} page_handler;

static HRESULT STDMETHODCALLTYPE handler_query(page_handler *This, REFIID riid, void **object) {
    *object = This;
    InterlockedIncrement(&This->uses);
    return S_OK;
}

static ULONG STDMETHODCALLTYPE handler_use(page_handler *This) { return InterlockedIncrement(&This->uses); }

static ULONG STDMETHODCALLTYPE handler_leave(page_handler *This) {
    LONG uses = InterlockedDecrement(&This->uses);
    if (uses == 0) {
        page_listener_leave(This->listener);
        g_free(This->address);
        g_free(This);
    }
    return uses;
}

typedef struct {
    HRESULT (STDMETHODCALLTYPE *QueryInterface)(page_handler *, REFIID, void **);
    ULONG (STDMETHODCALLTYPE *AddRef)(page_handler *);
    ULONG (STDMETHODCALLTYPE *Release)(page_handler *);
    void *Invoke;
} handler_vtbl;

#define HANDLER(name, invoke) static const handler_vtbl name = {handler_query, handler_use, handler_leave, (void *) invoke}

static void *new_handler(const handler_vtbl *vtbl, page_listener *listener, const char *address, int request) {
    page_handler *handler = g_new0(page_handler, 1);
    handler->vtbl = vtbl;
    handler->uses = 1;
    handler->listener = page_listener_use(listener);
    handler->address = g_strdup(address);
    handler->request = request;
    return handler;
}

static ICoreWebView2 *browser_of(komelia_webview_t webview) {
    ICoreWebView2 *browser = NULL;
    ICoreWebView2Controller *controller = webview_get_native_handle(
        komelia_webview_get_webview(webview), WEBVIEW_NATIVE_HANDLE_KIND_BROWSER_CONTROLLER);
    if (controller != NULL) controller->lpVtbl->get_CoreWebView2(controller, &browser);
    return browser;
}

static ICoreWebView2CookieManager *cookies_of(ICoreWebView2 *browser) {
    ICoreWebView2_2 *browser_2 = NULL;
    ICoreWebView2CookieManager *cookies = NULL;
    if (browser->lpVtbl->QueryInterface(browser, &IID_ICoreWebView2_2, (void **) &browser_2) != S_OK) return NULL;
    browser_2->lpVtbl->get_CookieManager(browser_2, &cookies);
    browser_2->lpVtbl->Release(browser_2);
    return cookies;
}

// a string of WebView2's as one of ours
static char *taken(LPWSTR text) {
    if (text == NULL) return g_strdup("");
    char *utf8 = toUTF8(text, 0, NULL);
    char *copy = g_strdup(utf8 == NULL ? "" : utf8);
    free(utf8);
    CoTaskMemFree(text);
    return copy;
}

static char *address_of(ICoreWebView2 *browser) {
    LPWSTR source = NULL;
    browser->lpVtbl->get_Source(browser, &source);
    return taken(source);
}

static HRESULT STDMETHODCALLTYPE starting(
    page_handler *This, ICoreWebView2 *sender, ICoreWebView2NavigationStartingEventArgs *args
) {
    LPWSTR uri = NULL;
    args->lpVtbl->get_Uri(args, &uri);
    char *address = taken(uri);
    if (!page_listener_tell(This->listener, PAGE_MAY_OPEN, address)) args->lpVtbl->put_Cancel(args, TRUE);
    g_free(address);
    return S_OK;
}

static HRESULT STDMETHODCALLTYPE source_changed(
    page_handler *This, ICoreWebView2 *sender, ICoreWebView2SourceChangedEventArgs *args
) {
    char *address = address_of(sender);
    page_listener_tell(This->listener, PAGE_OPENED, address);
    g_free(address);
    return S_OK;
}

// an answer without a page gets the browser's own, technical one, and nothing else tells that it is shown
static HRESULT STDMETHODCALLTYPE got_protocol(page_handler *This, HRESULT error, LPCWSTR json) {
    boolean is_browsers = json != NULL && wcsstr(json, L"chrome-error") != NULL;
    page_listener_tell(This->listener, is_browsers ? PAGE_EMPTY : PAGE_SHOWN, This->address);
    return S_OK;
}

HANDLER(got_protocol_vtbl, got_protocol);

static HRESULT STDMETHODCALLTYPE completed(
    page_handler *This, ICoreWebView2 *sender, ICoreWebView2NavigationCompletedEventArgs *args
) {
    BOOL is_success = FALSE;
    COREWEBVIEW2_WEB_ERROR_STATUS status = COREWEBVIEW2_WEB_ERROR_STATUS_UNKNOWN;
    args->lpVtbl->get_IsSuccess(args, &is_success);
    args->lpVtbl->get_WebErrorStatus(args, &status);
    char *address = address_of(sender);
    if (is_success) {
        page_listener_tell(This->listener, PAGE_SHOWN, address);
    } else switch (status) {
        // left for another page, or not opened
        case COREWEBVIEW2_WEB_ERROR_STATUS_OPERATION_CANCELED:
        case COREWEBVIEW2_WEB_ERROR_STATUS_CONNECTION_ABORTED:
            break;
        case COREWEBVIEW2_WEB_ERROR_STATUS_CERTIFICATE_COMMON_NAME_IS_INCORRECT:
        case COREWEBVIEW2_WEB_ERROR_STATUS_CERTIFICATE_EXPIRED:
        case COREWEBVIEW2_WEB_ERROR_STATUS_CLIENT_CERTIFICATE_CONTAINS_ERRORS:
        case COREWEBVIEW2_WEB_ERROR_STATUS_CERTIFICATE_REVOKED:
        case COREWEBVIEW2_WEB_ERROR_STATUS_CERTIFICATE_IS_INVALID:
            page_listener_tell(This->listener, PAGE_CERTIFICATE_REFUSED, address);
            break;
        default: {
            // an error of the server's may have a page to it
            ICoreWebView2ExecuteScriptCompletedHandler *handler =
                new_handler(&got_protocol_vtbl, This->listener, address, 0);
            sender->lpVtbl->ExecuteScript(sender, L"location.protocol", handler);
            handler->lpVtbl->Release(handler);
        }
    }
    g_free(address);
    return S_OK;
}

// one that wants a window of its own gets this one
static HRESULT STDMETHODCALLTYPE new_window(
    page_handler *This, ICoreWebView2 *sender, ICoreWebView2NewWindowRequestedEventArgs *args
) {
    LPWSTR uri = NULL;
    args->lpVtbl->put_Handled(args, TRUE);
    args->lpVtbl->get_Uri(args, &uri);
    if (uri != NULL) sender->lpVtbl->Navigate(sender, uri);
    CoTaskMemFree(uri);
    return S_OK;
}

static HRESULT STDMETHODCALLTYPE process_failed(
    page_handler *This, ICoreWebView2 *sender, ICoreWebView2ProcessFailedEventArgs *args
) {
    COREWEBVIEW2_PROCESS_FAILED_KIND kind;
    args->lpVtbl->get_ProcessFailedKind(args, &kind);
    // the others come back by themselves
    if (kind == COREWEBVIEW2_PROCESS_FAILED_KIND_BROWSER_PROCESS_EXITED
        || kind == COREWEBVIEW2_PROCESS_FAILED_KIND_RENDER_PROCESS_EXITED) {
        page_listener_tell(This->listener, PAGE_FAILED, "");
    }
    return S_OK;
}

static HRESULT STDMETHODCALLTYPE got_cookies(page_handler *This, HRESULT error, ICoreWebView2CookieList *list) {
    GString *line = g_string_new(NULL);
    UINT count = 0;
    if (error == S_OK && list != NULL) list->lpVtbl->get_Count(list, &count);
    for (UINT i = 0; i < count; i++) {
        ICoreWebView2Cookie *cookie = NULL;
        if (list->lpVtbl->GetValueAtIndex(list, i, &cookie) != S_OK) continue;
        LPWSTR text = NULL;
        cookie->lpVtbl->get_Name(cookie, &text);
        char *name = taken(text);
        text = NULL;
        cookie->lpVtbl->get_Value(cookie, &text);
        char *value = taken(text);
        g_string_append_printf(line, "%s%s=%s", line->len == 0 ? "" : "; ", name, value);
        g_free(name);
        g_free(value);
        cookie->lpVtbl->Release(cookie);
    }
    page_listener_cookies(This->listener, This->request, line->str);
    g_string_free(line, TRUE);
    return S_OK;
}

HANDLER(starting_vtbl, starting);
HANDLER(source_changed_vtbl, source_changed);
HANDLER(completed_vtbl, completed);
HANDLER(new_window_vtbl, new_window);
HANDLER(process_failed_vtbl, process_failed);
HANDLER(got_cookies_vtbl, got_cookies);

// what is typed isn't offered to whoever signs in next
static void keep_no_forms(ICoreWebView2 *browser) {
    ICoreWebView2Settings *settings = NULL;
    ICoreWebView2Settings4 *settings_4 = NULL;
    if (browser->lpVtbl->get_Settings(browser, &settings) != S_OK) return;
    if (settings->lpVtbl->QueryInterface(settings, &IID_ICoreWebView2Settings4, (void **) &settings_4) == S_OK) {
        settings_4->lpVtbl->put_IsGeneralAutofillEnabled(settings_4, FALSE);
        settings_4->lpVtbl->put_IsPasswordAutosaveEnabled(settings_4, FALSE);
        settings_4->lpVtbl->Release(settings_4);
    }
    settings->lpVtbl->Release(settings);
}

static void load(ICoreWebView2 *browser, const char *address) {
    wchar_t *uri = fromUTF8(address, 0, NULL);
    browser->lpVtbl->Navigate(browser, uri);
    free(uri);
}

static void put_cookie(ICoreWebView2CookieManager *cookies, const page_cookie *from) {
    wchar_t *name = fromUTF8(from->name, 0, NULL), *value = fromUTF8(from->value, 0, NULL);
    wchar_t *host = fromUTF8(from->host, 0, NULL);
    ICoreWebView2Cookie *cookie = NULL;
    if (cookies->lpVtbl->CreateCookie(cookies, name, value, host, L"/", &cookie) == S_OK) {
        cookie->lpVtbl->put_IsSecure(cookie, from->is_secure);
        cookies->lpVtbl->AddOrUpdateCookie(cookies, cookie);
        cookie->lpVtbl->Release(cookie);
    }
    free(name);
    free(value);
    free(host);
}

#define LISTEN(event, vtbl) do { \
        EventRegistrationToken token; \
        page_handler *handler = new_handler(&vtbl, listener, NULL, 0); \
        browser->lpVtbl->add_##event(browser, (void *) handler, &token); \
        handler_leave(handler); \
    } while (0)

void komelia_pages_open(komelia_webview_t webview, page_listener *listener, const char *address,
                        const page_cookie *cookies, int count) {
    ICoreWebView2 *browser = browser_of(webview);
    ICoreWebView2CookieManager *manager = browser == NULL ? NULL : cookies_of(browser);
    if (manager == NULL) {
        if (browser != NULL) browser->lpVtbl->Release(browser);
        page_listener_tell(listener, PAGE_FAILED, address);
        return;
    }
    LISTEN(NavigationStarting, starting_vtbl);
    LISTEN(SourceChanged, source_changed_vtbl);
    LISTEN(NavigationCompleted, completed_vtbl);
    LISTEN(NewWindowRequested, new_window_vtbl);
    LISTEN(ProcessFailed, process_failed_vtbl);
    keep_no_forms(browser);

    // whoever signed in here before is nobody any more
    manager->lpVtbl->DeleteAllCookies(manager);
    for (int i = 0; i < count; i++) put_cookie(manager, &cookies[i]);
    manager->lpVtbl->Release(manager);
    load(browser, address);
    browser->lpVtbl->Release(browser);
}

void komelia_pages_load(komelia_webview_t webview, const char *address) {
    ICoreWebView2 *browser = browser_of(webview);
    if (browser == NULL) return;
    load(browser, address);
    browser->lpVtbl->Release(browser);
}

void komelia_pages_read_cookies(komelia_webview_t webview, page_listener *listener, int request, const char *address) {
    ICoreWebView2 *browser = browser_of(webview);
    ICoreWebView2CookieManager *cookies = browser == NULL ? NULL : cookies_of(browser);
    if (cookies != NULL) {
        ICoreWebView2GetCookiesCompletedHandler *handler = new_handler(&got_cookies_vtbl, listener, NULL, request);
        wchar_t *uri = fromUTF8(address, 0, NULL);
        // refused at once: an answer all the same, or it is waited for without end
        if (cookies->lpVtbl->GetCookies(cookies, uri, handler) != S_OK) page_listener_cookies(listener, request, "");
        free(uri);
        handler->lpVtbl->Release(handler);
        cookies->lpVtbl->Release(cookies);
    }
    if (browser != NULL) browser->lpVtbl->Release(browser);
}

void komelia_pages_forget(komelia_webview_t webview, char **origins, int count) {
    ICoreWebView2 *browser = browser_of(webview);
    if (browser == NULL) return;
    ICoreWebView2CookieManager *cookies = cookies_of(browser);
    if (cookies != NULL) {
        cookies->lpVtbl->DeleteAllCookies(cookies);
        cookies->lpVtbl->Release(cookies);
    }
    for (int i = 0; i < count; i++) {
        // an origin has none of the characters that would need care here
        char *json = g_strdup_printf("{\"origin\":\"%s\",\"storageTypes\":\"all\"}", origins[i]);
        wchar_t *wide = fromUTF8(json, 0, NULL);
        browser->lpVtbl->CallDevToolsProtocolMethod(browser, L"Storage.clearDataForOrigin", wide, NULL);
        free(wide);
        g_free(json);
    }
    browser->lpVtbl->Release(browser);
}
