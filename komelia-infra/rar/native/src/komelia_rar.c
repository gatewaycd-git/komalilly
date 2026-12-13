// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
//
// Unpacks RAR files with libarchive. The file is read through a Java object (RarInput), so this needs to know nothing
// about paths, content URIs or descriptors. What an archive holds is listed by RarHeaders.kt; this goes from one file
// to the next, in the order of the archive.
#include <archive.h>
#include <archive_entry.h>
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>

#define CHUNK (256 * 1024)

typedef struct {
    struct archive *archive;
    JNIEnv *env; // of the call going on: each may come from another thread
    jobject input;
    jobject buffer; // a direct ByteBuffer over bytes
    jmethodID read;
    jmethodID seek;
    char bytes[CHUNK];
} Unpacker;

static void throw_io(JNIEnv *env, const char *message) {
    // one thrown by the input itself says more
    if ((*env)->ExceptionCheck(env)) return;
    jclass type = (*env)->FindClass(env, "java/io/IOException");
    if (type) (*env)->ThrowNew(env, type, message ? message : "The RAR file can't be read");
}

static la_ssize_t on_read(struct archive *archive, void *data, const void **bytes) {
    (void) archive;
    Unpacker *u = data;
    if ((*u->env)->ExceptionCheck(u->env)) return ARCHIVE_FATAL;
    jint count = (*u->env)->CallIntMethod(u->env, u->input, u->read, u->buffer);
    if ((*u->env)->ExceptionCheck(u->env)) return ARCHIVE_FATAL;
    *bytes = u->bytes;
    return count < 0 ? 0 : count;
}

static la_int64_t on_seek(struct archive *archive, void *data, la_int64_t offset, int whence) {
    (void) archive;
    Unpacker *u = data;
    if ((*u->env)->ExceptionCheck(u->env)) return ARCHIVE_FATAL;
    jlong at = (*u->env)->CallLongMethod(u->env, u->input, u->seek, (jlong) offset, (jint) whence);
    return (*u->env)->ExceptionCheck(u->env) ? ARCHIVE_FATAL : at;
}

static void release(JNIEnv *env, Unpacker *u) {
    u->env = env;
    if (u->archive) archive_read_free(u->archive);
    if (u->buffer) (*env)->DeleteGlobalRef(env, u->buffer);
    if (u->input) (*env)->DeleteGlobalRef(env, u->input);
    free(u);
}

JNIEXPORT jlong JNICALL Java_snd_komelia_rar_RarNative_open(JNIEnv *env, jobject self, jobject input) {
    (void) self;
    Unpacker *u = calloc(1, sizeof(Unpacker));
    if (!u) {
        throw_io(env, "Not enough memory to unpack the RAR file");
        return 0;
    }
    u->env = env;
    jclass type = (*env)->GetObjectClass(env, input);
    u->read = (*env)->GetMethodID(env, type, "read", "(Ljava/nio/ByteBuffer;)I");
    u->seek = u->read ? (*env)->GetMethodID(env, type, "seek", "(JI)J") : NULL;
    jobject buffer = u->seek ? (*env)->NewDirectByteBuffer(env, u->bytes, CHUNK) : NULL;
    u->buffer = buffer ? (*env)->NewGlobalRef(env, buffer) : NULL;
    u->input = u->buffer ? (*env)->NewGlobalRef(env, input) : NULL;
    u->archive = u->input ? archive_read_new() : NULL;
    if (!u->archive) {
        throw_io(env, "Not enough memory to unpack the RAR file");
        release(env, u);
        return 0;
    }
    archive_read_support_format_rar(u->archive);
    archive_read_support_format_rar5(u->archive);
    archive_read_set_seek_callback(u->archive, on_seek);
    if (archive_read_open(u->archive, u, NULL, on_read, NULL) != ARCHIVE_OK) {
        throw_io(env, archive_error_string(u->archive));
        release(env, u);
        return 0;
    }
    return (jlong) (intptr_t) u;
}

JNIEXPORT jboolean JNICALL Java_snd_komelia_rar_RarNative_next(JNIEnv *env, jobject self, jlong handle) {
    (void) self;
    Unpacker *u = (Unpacker *) (intptr_t) handle;
    u->env = env;
    struct archive_entry *entry;
    int result = archive_read_next_header(u->archive, &entry);
    // a warning is about something that isn't used here: a name, a date, an owner
    if (result == ARCHIVE_OK || result == ARCHIVE_WARN) return JNI_TRUE;
    if (result != ARCHIVE_EOF) throw_io(env, archive_error_string(u->archive));
    return JNI_FALSE;
}

JNIEXPORT jint JNICALL Java_snd_komelia_rar_RarNative_read(JNIEnv *env, jobject self, jlong handle, jbyteArray into) {
    (void) self;
    Unpacker *u = (Unpacker *) (intptr_t) handle;
    u->env = env;
    jsize size = (*env)->GetArrayLength(env, into);
    // not GetPrimitiveArrayCritical: Java is called while it unpacks
    jbyte *bytes = (*env)->GetByteArrayElements(env, into, NULL);
    if (!bytes) return -1; // out of memory, which is thrown already
    la_ssize_t count = archive_read_data(u->archive, bytes, size);
    if (count < 0) {
        (*env)->ReleaseByteArrayElements(env, into, bytes, JNI_ABORT);
        throw_io(env, archive_error_string(u->archive));
        return -1;
    }
    (*env)->ReleaseByteArrayElements(env, into, bytes, 0);
    return count == 0 ? -1 : (jint) count;
}

JNIEXPORT void JNICALL Java_snd_komelia_rar_RarNative_close(JNIEnv *env, jobject self, jlong handle) {
    (void) self;
    if (handle) release(env, (Unpacker *) (intptr_t) handle);
}
