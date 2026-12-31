// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
// The browser for the pages of a sign-in service in front of a server: the calls from the app, and those back to it.
#include "sign_in_pages.h"

#include <glib.h>
#include <webview/webview.h>

page_listener *page_listener_use(page_listener *listener) {
    listener->uses++;
    return listener;
}

void page_listener_leave(page_listener *listener) {
    if (listener == NULL || --listener->uses > 0) return;
    JNIEnv *env = NULL;
    int requires_detach = jvm_attach_if_necessary(listener->jvm, &env);
    (*env)->DeleteGlobalRef(env, listener->object);
    if (requires_detach) (*listener->jvm)->DetachCurrentThread(listener->jvm);
    g_free(listener);
}

// true: the app's side failed; said, and not left for the next call to stumble over
static int has_failed(JNIEnv *env) {
    if (!(*env)->ExceptionCheck(env)) return 0;
    (*env)->ExceptionDescribe(env);
    (*env)->ExceptionClear(env);
    return 1;
}

int page_listener_tell(page_listener *listener, page_event event, const char *address) {
    JNIEnv *env = NULL;
    int requires_detach = jvm_attach_if_necessary(listener->jvm, &env);
    jstring jvm_address = (*env)->NewStringUTF(env, address == NULL ? "" : address);
    jboolean goes_on = (*env)->CallBooleanMethod(env, listener->object, listener->page, (jint) event, jvm_address);
    if (has_failed(env)) goes_on = JNI_FALSE;
    // the browser's loop is one long call of the app's: nothing is let go of by itself
    (*env)->DeleteLocalRef(env, jvm_address);
    if (requires_detach) (*listener->jvm)->DetachCurrentThread(listener->jvm);
    return goes_on;
}

void page_listener_cookies(page_listener *listener, int request, const char *line) {
    JNIEnv *env = NULL;
    int requires_detach = jvm_attach_if_necessary(listener->jvm, &env);
    jstring jvm_line = (*env)->NewStringUTF(env, line);
    (*env)->CallVoidMethod(env, listener->object, listener->cookies, (jint) request, jvm_line);
    has_failed(env);
    (*env)->DeleteLocalRef(env, jvm_line);
    if (requires_detach) (*listener->jvm)->DetachCurrentThread(listener->jvm);
}

// What one call of the app's takes along to the browser's thread
typedef struct {
    komelia_webview_t webview;
    page_listener *listener;
    char *address;
    char **texts;
    int count;
    int request;
} page_call;

static page_call *new_call(JNIEnv *env, komelia_webview_t webview, jstring address, jobjectArray texts) {
    page_call *call = g_new0(page_call, 1);
    call->webview = webview;
    if (address != NULL) {
        const char *chars = (*env)->GetStringUTFChars(env, address, NULL);
        call->address = g_strdup(chars);
        (*env)->ReleaseStringUTFChars(env, address, chars);
    }
    if (texts != NULL) {
        call->count = (*env)->GetArrayLength(env, texts);
        call->texts = g_new0(char *, call->count + 1);
        for (int i = 0; i < call->count; i++) {
            jstring text = (*env)->GetObjectArrayElement(env, texts, i);
            const char *chars = (*env)->GetStringUTFChars(env, text, NULL);
            call->texts[i] = g_strdup(chars);
            (*env)->ReleaseStringUTFChars(env, text, chars);
            (*env)->DeleteLocalRef(env, text);
        }
    }
    return call;
}

static void free_call(page_call *call) {
    page_listener_leave(call->listener);
    g_free(call->address);
    g_strfreev(call->texts);
    g_free(call);
}

static void send_call(page_call *call, void (*run)(webview_t, void *)) {
    webview_dispatch(komelia_webview_get_webview(call->webview), run, call);
}

static void run_open(webview_t webview, void *data) {
    page_call *call = data;
    int count = call->count / 4;
    page_cookie *cookies = g_new0(page_cookie, count + 1);
    for (int i = 0; i < count; i++) {
        char **texts = call->texts + i * 4;
        cookies[i] = (page_cookie) {texts[0], texts[1][0] != 0, texts[2], texts[3]};
    }
    komelia_pages_open(call->webview, call->listener, call->address, cookies, count);
    g_free(cookies);
    free_call(call);
}

static void run_load(webview_t webview, void *data) {
    page_call *call = data;
    komelia_pages_load(call->webview, call->address);
    free_call(call);
}

static void run_read_cookies(webview_t webview, void *data) {
    page_call *call = data;
    komelia_pages_read_cookies(call->webview, call->listener, call->request, call->address);
    free_call(call);
}

static void run_forget(webview_t webview, void *data) {
    page_call *call = data;
    komelia_pages_forget(call->webview, call->texts, call->count);
    free_call(call);
}

static page_listener *new_listener(JNIEnv *env, jobject jvm_listener) {
    page_listener *listener = g_new0(page_listener, 1);
    listener->uses = 1;
    (*env)->GetJavaVM(env, &listener->jvm);
    listener->object = (*env)->NewGlobalRef(env, jvm_listener);
    jclass class = (*env)->GetObjectClass(env, jvm_listener);
    listener->page = (*env)->GetMethodID(env, class, "page", "(ILjava/lang/String;)Z");
    listener->cookies = (*env)->GetMethodID(env, class, "cookies", "(ILjava/lang/String;)V");
    return listener;
}

JNIEXPORT jboolean JNICALL Java_snd_webview_KomeliaWebview_canOpenPages(JNIEnv *env, jclass this) { return JNI_TRUE; }

JNIEXPORT void JNICALL Java_snd_webview_KomeliaWebview_openPages(
    JNIEnv *env, jobject this, jstring address, jobjectArray cookies, jobject jvm_listener
) {
    komelia_webview_t webview = komelia_webview_from_jvm(env, this);
    if (webview == NULL) return;
    page_call *call = new_call(env, webview, address, cookies);
    call->listener = new_listener(env, jvm_listener);
    send_call(call, run_open);
}

JNIEXPORT void JNICALL Java_snd_webview_KomeliaWebview_loadPage(JNIEnv *env, jobject this, jstring address) {
    komelia_webview_t webview = komelia_webview_from_jvm(env, this);
    if (webview != NULL) send_call(new_call(env, webview, address, NULL), run_load);
}

JNIEXPORT void JNICALL Java_snd_webview_KomeliaWebview_readCookies(
    JNIEnv *env, jobject this, jint request, jstring address, jobject jvm_listener
) {
    komelia_webview_t webview = komelia_webview_from_jvm(env, this);
    if (webview == NULL) return;
    page_call *call = new_call(env, webview, address, NULL);
    call->request = request;
    call->listener = new_listener(env, jvm_listener);
    send_call(call, run_read_cookies);
}

JNIEXPORT void JNICALL Java_snd_webview_KomeliaWebview_forgetPages(JNIEnv *env, jobject this, jobjectArray origins) {
    komelia_webview_t webview = komelia_webview_from_jvm(env, this);
    if (webview != NULL) send_call(new_call(env, webview, NULL, origins), run_forget);
}
