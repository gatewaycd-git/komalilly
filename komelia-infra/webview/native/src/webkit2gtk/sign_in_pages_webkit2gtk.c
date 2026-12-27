// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
// A browser of its own beside the books': their extension sends every request to the app instead of the network. Nothing it
// keeps outlives it.
#include "sign_in_pages_webkit2gtk.h"

#include <libsoup/soup.h>
#include <webkit2/webkit2.h>

#define KEY "komelia-sign-in-pages"

typedef struct {
    page_listener *listener;
    WebKitWebContext *context;
    WebKitWebView *view;
    GtkWidget *books;
    // the page being opened didn't come: its end is told as well
    gboolean has_failed;
} sign_in_pages;

static sign_in_pages *pages_of(GtkWidget *toplevel) { return g_object_get_data(G_OBJECT(toplevel), KEY); }

GtkWidget *komelia_pages_view_or(GtkWidget *toplevel, GtkWidget *books) {
    sign_in_pages *pages = pages_of(toplevel);
    return pages == NULL ? books : GTK_WIDGET(pages->view);
}

static WebKitCookieManager *cookies_of(sign_in_pages *pages) {
    return webkit_website_data_manager_get_cookie_manager(
        webkit_web_context_get_website_data_manager(pages->context));
}

static gboolean is_web(const char *uri) {
    const char *known[] = {"http:", "https:", "about:", "data:", "blob:"};
    for (int i = 0; uri != NULL && i < G_N_ELEMENTS(known); i++) {
        if (g_ascii_strncasecmp(uri, known[i], strlen(known[i])) == 0) return TRUE;
    }
    return FALSE;
}

static gboolean decide(WebKitWebView *view, WebKitPolicyDecision *decision, WebKitPolicyDecisionType type, gpointer) {
    if (type == WEBKIT_POLICY_DECISION_TYPE_RESPONSE) return FALSE;
    WebKitNavigationAction *action =
        webkit_navigation_policy_decision_get_navigation_action(WEBKIT_NAVIGATION_POLICY_DECISION(decision));
    WebKitURIRequest *request = webkit_navigation_action_get_request(action);
    gboolean is_known = is_web(webkit_uri_request_get_uri(request));
    if (is_known && type == WEBKIT_POLICY_DECISION_TYPE_NAVIGATION_ACTION) return FALSE;
    // one that wants a window of its own gets this one
    if (is_known) webkit_web_view_load_request(view, request);
    webkit_policy_decision_ignore(decision);
    return TRUE;
}

typedef struct {
    page_listener *listener;
    char *address;
    int request;
} answer_to;

static answer_to *new_answer(sign_in_pages *pages, const char *address, int request) {
    answer_to *answer = g_new0(answer_to, 1);
    answer->listener = page_listener_use(pages->listener);
    answer->address = g_strdup(address);
    answer->request = request;
    return answer;
}

static void free_answer(answer_to *answer) {
    page_listener_leave(answer->listener);
    g_free(answer->address);
    g_free(answer);
}

static void got_error_page(GObject *resource, GAsyncResult *result, gpointer data) {
    answer_to *answer = data;
    gsize length = 0;
    guchar *page = webkit_web_resource_get_data_finish(WEBKIT_WEB_RESOURCE(resource), result, &length, NULL);
    // for nothing at all, WebKit gives one byte
    gboolean is_empty = page == NULL || length <= 1;
    page_listener_tell(answer->listener, is_empty ? PAGE_EMPTY : PAGE_SHOWN, answer->address);
    g_free(page);
    free_answer(answer);
}

static void changed(WebKitWebView *view, WebKitLoadEvent event, gpointer data) {
    sign_in_pages *pages = data;
    const char *address = webkit_web_view_get_uri(view);
    switch (event) {
        case WEBKIT_LOAD_STARTED:
            pages->has_failed = FALSE;
        case WEBKIT_LOAD_REDIRECTED:
            if (!page_listener_tell(pages->listener, PAGE_MAY_OPEN, address)) {
                pages->has_failed = TRUE;
                webkit_web_view_stop_loading(view);
            }
            break;
        case WEBKIT_LOAD_COMMITTED:
            page_listener_tell(pages->listener, PAGE_OPENED, address);
            break;
        case WEBKIT_LOAD_FINISHED: {
            if (pages->has_failed) break;
            WebKitWebResource *page = webkit_web_view_get_main_resource(view);
            WebKitURIResponse *response = page == NULL ? NULL : webkit_web_resource_get_response(page);
            // an error may have a page to it, or nothing at all
            if (response != NULL && webkit_uri_response_get_status_code(response) >= 400) {
                webkit_web_resource_get_data(page, NULL, got_error_page, new_answer(pages, address, 0));
            } else page_listener_tell(pages->listener, PAGE_SHOWN, address);
            break;
        }
    }
}

static gboolean failed(WebKitWebView *view, WebKitLoadEvent event, const char *address, GError *error, gpointer data) {
    sign_in_pages *pages = data;
    pages->has_failed = TRUE;
    // left for another page, or not opened by decide()
    if (g_error_matches(error, WEBKIT_NETWORK_ERROR, WEBKIT_NETWORK_ERROR_CANCELLED)
        || g_error_matches(error, WEBKIT_POLICY_ERROR, WEBKIT_POLICY_ERROR_FRAME_LOAD_INTERRUPTED_BY_POLICY_CHANGE)) {
        return TRUE;
    }
    page_listener_tell(pages->listener, PAGE_FAILED, address);
    return TRUE;
}

static gboolean certificate_refused(
    WebKitWebView *view, const char *address, GTlsCertificate *certificate, GTlsCertificateFlags errors, gpointer data
) {
    sign_in_pages *pages = data;
    pages->has_failed = TRUE;
    page_listener_tell(pages->listener, PAGE_CERTIFICATE_REFUSED, address);
    return TRUE;
}

static void ended(WebKitWebView *view, WebKitWebProcessTerminationReason reason, gpointer data) {
    page_listener_tell(((sign_in_pages *) data)->listener, PAGE_FAILED, "");
}

void komelia_pages_open(komelia_webview_t webview, page_listener *listener, const char *address,
                        const page_cookie *cookies, int count) {
    GtkWidget *toplevel = komelia_webview_get_toplevel(webview);
    if (pages_of(toplevel) != NULL) return;
    sign_in_pages *pages = g_new0(sign_in_pages, 1);
    pages->listener = page_listener_use(listener);
    pages->context = webkit_web_context_new_ephemeral();
    pages->view = WEBKIT_WEB_VIEW(webkit_web_view_new_with_context(pages->context));
    pages->books = webview_get_native_handle(
        komelia_webview_get_webview(webview), WEBVIEW_NATIVE_HANDLE_KIND_BROWSER_CONTROLLER);
    g_signal_connect(pages->view, "decide-policy", G_CALLBACK(decide), pages);
    g_signal_connect(pages->view, "load-changed", G_CALLBACK(changed), pages);
    g_signal_connect(pages->view, "load-failed", G_CALLBACK(failed), pages);
    g_signal_connect(pages->view, "load-failed-with-tls-errors", G_CALLBACK(certificate_refused), pages);
    g_signal_connect(pages->view, "web-process-terminated", G_CALLBACK(ended), pages);

    g_object_ref(pages->books);
    gtk_container_remove(GTK_CONTAINER(toplevel), pages->books);
    gtk_container_add(GTK_CONTAINER(toplevel), GTK_WIDGET(pages->view));
    gtk_widget_show(GTK_WIDGET(pages->view));
    g_object_set_data(G_OBJECT(toplevel), KEY, pages);

    for (int i = 0; i < count; i++) {
        SoupCookie *cookie = soup_cookie_new(cookies[i].name, cookies[i].value, cookies[i].host, "/", -1);
        soup_cookie_set_secure(cookie, cookies[i].is_secure);
        webkit_cookie_manager_add_cookie(cookies_of(pages), cookie, NULL, NULL, NULL);
        soup_cookie_free(cookie);
    }
    webkit_web_view_load_uri(pages->view, address);
    gtk_widget_grab_focus(GTK_WIDGET(pages->view));
}

void komelia_pages_load(komelia_webview_t webview, const char *address) {
    sign_in_pages *pages = pages_of(komelia_webview_get_toplevel(webview));
    if (pages != NULL) webkit_web_view_load_uri(pages->view, address);
}

static void got_cookies(GObject *manager, GAsyncResult *result, gpointer data) {
    answer_to *answer = data;
    GList *cookies = webkit_cookie_manager_get_cookies_finish(WEBKIT_COOKIE_MANAGER(manager), result, NULL);
    GString *line = g_string_new(NULL);
    for (GList *next = cookies; next != NULL; next = next->next) {
        g_string_append_printf(line, "%s%s=%s", line->len == 0 ? "" : "; ",
                               soup_cookie_get_name(next->data), soup_cookie_get_value(next->data));
    }
    page_listener_cookies(answer->listener, answer->request, line->str);
    g_string_free(line, TRUE);
    g_list_free_full(cookies, (GDestroyNotify) soup_cookie_free);
    free_answer(answer);
}

void komelia_pages_read_cookies(komelia_webview_t webview, page_listener *listener, int request, const char *address) {
    sign_in_pages *pages = pages_of(komelia_webview_get_toplevel(webview));
    if (pages == NULL) return;
    webkit_cookie_manager_get_cookies(cookies_of(pages), address, NULL, got_cookies,
                                      new_answer(pages, address, request));
}

// it kept everything in memory only, and goes with the page
void komelia_pages_forget(komelia_webview_t webview, char **origins, int count) {}

void komelia_pages_end(GtkWidget *toplevel) {
    sign_in_pages *pages = pages_of(toplevel);
    if (pages == NULL) return;
    g_object_set_data(G_OBJECT(toplevel), KEY, NULL);
    g_signal_handlers_disconnect_by_data(pages->view, pages);
    gtk_container_remove(GTK_CONTAINER(toplevel), GTK_WIDGET(pages->view));
    gtk_container_add(GTK_CONTAINER(toplevel), pages->books);
    g_object_unref(pages->books);
    g_object_unref(pages->context);
    page_listener_leave(pages->listener);
    g_free(pages);
}
