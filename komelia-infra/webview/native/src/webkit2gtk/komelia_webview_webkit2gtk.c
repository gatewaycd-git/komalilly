// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
#include "../komelia_webview.h"
#include "../komelia_callbacks.h"
#include "sign_in_pages_webkit2gtk.h"
#include <gtk/gtk.h>
#include <gtk/gtkx.h>
#include <gdk/gdk.h>
#include <gdk/gdkx.h>
#include <jni.h>
#include <jawt.h>
#include <jawt_md.h>
#include <X11/X.h>
#include <webkit2/webkit2.h>
#include <webview/webview.h>

// webview library initializes webkit webview with default context
// That context is stored in static variable and is reused when new webview is created
//
// there's no way to unregister uri handler
// registering uri scheme second time will cause error
// use static variable to use it inside callback
static request_interceptor *static_interceptor = NULL;
static gboolean scheme_is_registered = false;
static GMutex mutex;

typedef struct {
    webview_t webview;
    JavaVM *jvm;
    GHashTable *bind_callbacks;
    request_interceptor *interceptor;
    GtkWidget *gtk_toplevel;
    Window xwindow;
    gboolean is_closing;
} webkit2gtk_data;

static char *extensions_dir = NULL;

static void komelia_uri_scheme_request_cb(WebKitURISchemeRequest *request, gpointer) {
    const gchar *uri = webkit_uri_scheme_request_get_uri(request);
    if (static_interceptor == NULL) {
        GError *error = g_error_new(WEBKIT_NETWORK_ERROR,
                                    WEBKIT_NETWORK_ERROR_FAILED,
                                    "interceptor is not initialized");
        webkit_uri_scheme_request_finish_error(request, error);
        g_error_free(error);
        return;
    }


    load_result_t *result = NULL;
    if (strncmp("komelia", uri, 7) == 0) {
        char *normalized_uri = malloc(sizeof(char) * (strlen(uri) + 10));
        strcpy(normalized_uri, "http");
        strcat(normalized_uri, uri + 7);
        result = komelia_interceptor_run(static_interceptor, normalized_uri);
        free(normalized_uri);
    } else {
        result = komelia_interceptor_run(static_interceptor, uri);
    }

    if (result == NULL) {
        GError *error = g_error_new(WEBKIT_NETWORK_ERROR, WEBKIT_NETWORK_ERROR_FAILED,
                                    "Invalid result");
        webkit_uri_scheme_request_finish_error(request, error);
        g_error_free(error);
        return;
    }


    GInputStream *stream = g_memory_input_stream_new_from_data(result->data, result->size, g_free);
    webkit_uri_scheme_request_finish(request, stream, result->size, result->content_type);

    g_object_unref(stream);
    free(result->content_type);
    free(result);
}

GtkWidget *xembed_gtk_plug(JNIEnv *env, jobject awt_component) {
    Window awt_xwindow = 0;
    JAWT_DrawingSurface *ds;
    JAWT_DrawingSurfaceInfo *dsi;
    jint lock;
    JAWT awt;
    awt.version = JAWT_VERSION_9;

    if (!JAWT_GetAWT(env, &awt)) {
        komelia_throw_jvm_exception(env, "Can't load JAWT");
        return NULL;
    }

    ds = awt.GetDrawingSurface(env, awt_component);
    if (ds == NULL) {
        komelia_throw_jvm_exception(env, "Can't get drawing surface");
        return NULL;
    }

    lock = ds->Lock(ds);
    if ((lock & JAWT_LOCK_ERROR) != 0) {
        awt.FreeDrawingSurface(ds);
        komelia_throw_jvm_exception(env, "Can't get drawing surface lock");
        return NULL;
    }

    dsi = ds->GetDrawingSurfaceInfo(ds);
    if (dsi == NULL) {
        komelia_throw_jvm_exception(env, "Can't get drawing surface info");
    } else {
        JAWT_X11DrawingSurfaceInfo *xdsi = dsi->platformInfo;
        if (xdsi != NULL) {
            awt_xwindow = xdsi->drawable;
        } else {
            komelia_throw_jvm_exception(env, "Can't get X11 platform info");
        }
        ds->FreeDrawingSurfaceInfo(dsi);
    }
    ds->Unlock(ds);
    awt.FreeDrawingSurface(ds);

    if (awt_xwindow == 0) {
        komelia_throw_jvm_exception(env, "Can't get awt X11 window");
        return NULL;
    }
    return gtk_plug_new(awt_xwindow);
}

// fork: the app says where it put the extension, before the first webview
JNIEXPORT void JNICALL Java_snd_webview_WebviewSharedLibraries_setExtensionsDirectory(
    JNIEnv *env,
    jobject this,
    jstring directory
) {
    const char *chars = (*env)->GetStringUTFChars(env, directory, 0);
    if (chars == NULL) return;
    g_mutex_lock(&mutex);
    g_free(extensions_dir);
    extensions_dir = g_strdup(chars);
    g_mutex_unlock(&mutex);
    (*env)->ReleaseStringUTFChars(env, directory, chars);
}

static void
initialize_web_extensions(WebKitWebContext *context, gpointer) {
    if (extensions_dir != NULL) {
        webkit_web_context_set_web_extensions_directory(context, extensions_dir);
    }
}

void komelia_register_request_interceptor(komelia_webview_t webview, request_interceptor *interceptor) {
    g_mutex_lock(&mutex);

    webkit2gtk_data *webview_data = webview;
    if (webview_data->interceptor != NULL) {
        komelia_interceptor_destroy(webview_data->interceptor);
    }
    webview_data->interceptor = interceptor;

    static_interceptor = interceptor;

    if (scheme_is_registered) {
        g_mutex_unlock(&mutex);
        return;
    }

    webkit_web_context_register_uri_scheme(
        webkit_web_context_get_default(),
        "komelia",
        komelia_uri_scheme_request_cb,
        NULL,
        NULL
    );

    webkit_web_context_register_uri_scheme(
        webkit_web_context_get_default(),
        "komelias",
        komelia_uri_scheme_request_cb,
        NULL,
        NULL
    );

    scheme_is_registered = true;
    g_mutex_unlock(&mutex);
}

// fork (24 Dec): the app's window can go while the page's still draws in it; GDK ends the whole app at an error of X
static void ignore_x_errors(void) {
    static gboolean is_done = FALSE;
    GdkDisplay *display = gdk_display_get_default();
    if (is_done || display == NULL || !GDK_IS_X11_DISPLAY(display)) return;
    gdk_x11_display_error_trap_push(display);
    is_done = TRUE;
}

komelia_webview_t komelia_webview_create(JNIEnv *env, jobject awt_window) {
    gtk_init_check(0, NULL);
    gdk_set_allowed_backends("x11");
    ignore_x_errors();
    g_signal_connect(webkit_web_context_get_default (),
                     "initialize-web-extensions",
                     G_CALLBACK (initialize_web_extensions),
                     NULL);
    GtkWidget *gtk_plug = xembed_gtk_plug(env, awt_window);
    if (gtk_plug == NULL) return NULL;

    webkit2gtk_data *webview_data = malloc(sizeof(webkit2gtk_data));
    (*env)->GetJavaVM(env, &webview_data->jvm);
    webview_data->bind_callbacks = g_hash_table_new_full(g_str_hash,
                                                         g_str_equal,
                                                         NULL,
                                                         komelia_bind_callback_destroy);
    webview_data->interceptor = NULL;


    // fork (24 Dec): ours until the page is gone: taken out of the app's window it would end itself
    g_object_ref(gtk_plug);
    g_signal_connect(gtk_plug, "delete-event", G_CALLBACK(gtk_true), NULL);
    webview_data->gtk_toplevel = gtk_plug;
    webview_data->is_closing = FALSE;

    gtk_widget_show(gtk_plug);
    webview_data->xwindow = GDK_WINDOW_XID(gtk_widget_get_window(gtk_plug));
    webview_t webview = webview_create(0, gtk_plug);
    // fork (24 Dec): said, where the reader stayed empty
    if (webview == NULL) {
        gtk_widget_destroy(gtk_plug);
        g_object_unref(gtk_plug);
        g_hash_table_destroy(webview_data->bind_callbacks);
        free(webview_data);
        komelia_throw_jvm_exception(env, "WebKitGTK didn't start");
        return NULL;
    }

    WebKitWebView *webkit_webview = webview_get_native_handle(webview, WEBVIEW_NATIVE_HANDLE_KIND_BROWSER_CONTROLLER);
    WebKitSettings *setting = webkit_web_view_get_settings(webkit_webview);
    webkit_settings_set_enable_developer_extras(setting, true);

    // WebKitWebInspector *inspector = webkit_web_view_get_inspector(webkit_webview);
    // webkit_web_inspector_show(WEBKIT_WEB_INSPECTOR(inspector));

    webview_data->webview = webview;
    return webview_data;
}

webview_t komelia_webview_get_webview(komelia_webview_t data) {
    return ((webkit2gtk_data *) data)->webview;
}

GtkWidget *komelia_webview_get_toplevel(komelia_webview_t data) {
    return ((webkit2gtk_data *) data)->gtk_toplevel;
}

JavaVM *komelia_webview_get_jvm(komelia_webview_t data) {
    return ((webkit2gtk_data *) data)->jvm;
}

void komelia_webview_bind(komelia_webview_t webview, bind_callback_t *callback) {
    webkit2gtk_data *webview_data = webview;
    g_hash_table_insert(webview_data->bind_callbacks, callback->name_chars, callback);
    webview_bind(webview_data->webview, callback->name_chars, komelia_bind_callback_run, callback);
}

typedef struct {
    int width;
    int height;
} page_size;

static void set_size_callback(webview_t webview, void *data) {
    page_size *size = data;
    webview_set_size(webview, size->width, size->height, WEBVIEW_HINT_NONE);
    free(size);
}

// fork (24 Dec): by the page's own thread; GTK belongs to one thread, and the app says its size from another
void komelia_webview_set_size(komelia_webview_t data, int width, int height) {
    page_size *size = malloc(sizeof(page_size));
    size->width = width;
    size->height = height;
    webview_dispatch(komelia_webview_get_webview(data), set_size_callback, size);
}

// the window right under the screen's own that has this one in it; None when it is gone
static Window outermost(Display *display, Window window) {
    while (window != None && window != PointerRoot) {
        Window root = None, parent = None, *children = NULL;
        unsigned int count = 0;
        if (!XQueryTree(display, window, &root, &parent, &children, &count)) return None;
        if (children != NULL) XFree(children);
        if (parent == root || parent == None) return window;
        window = parent;
    }
    return None;
}

static void focus_callback(webview_t webview, void *data) {
    webkit2gtk_data *webview_data = data;
    Display *display = GDK_DISPLAY_XDISPLAY(gtk_widget_get_display(webview_data->gtk_toplevel));
    // asked for a moment ago: by now another window may be the one in use
    Window focused = None;
    int revert_to;
    XGetInputFocus(display, &focused, &revert_to);
    Window app_window = outermost(display, webview_data->xwindow);
    if (app_window == None || outermost(display, focused) != app_window) return;

    gtk_widget_grab_focus(komelia_pages_view_or(
        webview_data->gtk_toplevel, webview_get_native_handle(webview, WEBVIEW_NATIVE_HANDLE_KIND_BROWSER_CONTROLLER)));
    // refused when it isn't on the screen (any more): see ignore_x_errors
    XSetInputFocus(display, webview_data->xwindow, RevertToParent, CurrentTime);
    XFlush(display);
}

// fork (26 Dec): the page's window is one of its own in the app's: X gives it no keys until it is told to
void komelia_webview_focus(komelia_webview_t data) {
    webview_dispatch(komelia_webview_get_webview(data), focus_callback, data);
}

static void stop_loop_callback(webview_t webview, void *data) {
    webkit2gtk_data *webview_data = data;
    webview_data->is_closing = TRUE;
    webview_terminate(webview);
}

static gboolean set_true(gpointer data) {
    *(gboolean *) data = TRUE;
    return G_SOURCE_REMOVE;
}

static void forget_webview(gpointer name, gpointer callback, gpointer data) {
    ((bind_callback_t *) callback)->webview = NULL;
}

// fork (24 Dec): once the loop has ended. It was in the loop: its end was written into the freed web view, so the loop
// could go on for good (the next book stayed empty), and a message still on its way from the page ended the app.
void komelia_webview_loop_ended(komelia_webview_t data) {
    webkit2gtk_data *webview_data = data;
    if (!webview_data->is_closing) return;

    // nothing new comes from the page
    WebKitWebView *page = webview_get_native_handle(
        webview_data->webview, WEBVIEW_NATIVE_HANDLE_KIND_BROWSER_CONTROLLER);
    WebKitUserContentManager *manager = webkit_web_view_get_user_content_manager(page);
    g_signal_handlers_disconnect_matched(
        manager, G_SIGNAL_MATCH_ID,
        g_signal_lookup("script-message-received", WEBKIT_TYPE_USER_CONTENT_MANAGER),
        0, NULL, NULL, NULL);
    g_mutex_lock(&mutex);
    if (static_interceptor == webview_data->interceptor) static_interceptor = NULL;
    g_mutex_unlock(&mutex);

    komelia_pages_end(webview_data->gtk_toplevel);

    // what came before still uses it
    gboolean is_through = FALSE;
    g_idle_add_full(G_PRIORITY_HIGH_IDLE, set_true, &is_through, NULL);
    while (!is_through) g_main_context_iteration(NULL, TRUE);

    webview_destroy(webview_data->webview);
    gtk_widget_destroy(webview_data->gtk_toplevel);
    g_object_unref(webview_data->gtk_toplevel);

    g_hash_table_foreach(webview_data->bind_callbacks, forget_webview, NULL);
    g_hash_table_destroy(webview_data->bind_callbacks);
    if (webview_data->interceptor != NULL) {
        komelia_interceptor_destroy(webview_data->interceptor);
    }
    free(webview_data);
}

// fork (24 Dec): out of the app's window, which may go right after this. Its own connection: this isn't GTK's thread.
static void take_out(Window xwindow) {
    Display *display = XOpenDisplay(NULL);
    if (display == NULL) return;
    XUnmapWindow(display, xwindow);
    XReparentWindow(display, xwindow, DefaultRootWindow(display), 0, 0);
    XSync(display, False);
    XCloseDisplay(display);
}

void komelia_webview_destroy(komelia_webview_t data) {
    webkit2gtk_data *webview_data = data;
    take_out(webview_data->xwindow);
    webview_dispatch(webview_data->webview, stop_loop_callback, data);
}
