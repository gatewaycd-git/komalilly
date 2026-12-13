// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
//
// Unpacks RAR files: RAR 5 to 7 with libarchive, older ones with unarr. The file is read through a Java object (RarInput), so this needs to know nothing
// about paths, content URIs or descriptors. What an archive holds is listed by RarHeaders.kt; this goes from one file
// to the next, in the order of the archive.
#include <archive.h>
#include <archive_entry.h>
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <rar/rar.h> // unarr's, with what it keeps of a RAR file

#define CHUNK (256 * 1024)

typedef struct {
    struct archive *archive; // for RAR 5 to 7, or
    ar_archive *old;         // for RAR 1.5 to 4
    ar_stream *old_stream;
    size_t old_left;   // of the file it is at
    int64_t at;        // unarr reads a few bytes at a time: where it is in the RAR file,
    int64_t bytes_at;  // where bytes starts in it,
    size_t bytes_count; // and how many there are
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

static int64_t seek_to(Unpacker *u, int64_t offset, int whence) {
    return on_seek(NULL, u, offset, whence);
}

static size_t old_read(void *data, void *into, size_t count) {
    Unpacker *u = data;
    size_t done = 0;
    while (done < count) {
        if (u->at < u->bytes_at || u->at >= u->bytes_at + (int64_t) u->bytes_count) {
            const void *ignored;
            u->bytes_count = 0;
            if (seek_to(u, u->at, SEEK_SET) != u->at) break;
            la_ssize_t more = on_read(NULL, u, &ignored);
            if (more <= 0) break;
            u->bytes_at = u->at;
            u->bytes_count = (size_t) more;
        }
        size_t from = (size_t) (u->at - u->bytes_at);
        size_t some = u->bytes_count - from < count - done ? u->bytes_count - from : count - done;
        memcpy((char *) into + done, u->bytes + from, some);
        done += some;
        u->at += (int64_t) some;
    }
    return done;
}

static bool old_seek(void *data, off64_t offset, int whence) {
    Unpacker *u = data;
    int64_t from = 0;
    if (whence == SEEK_CUR) from = u->at;
    if (whence == SEEK_END) from = seek_to(u, 0, SEEK_END);
    if (from < 0 || offset > INT64_MAX - from || from + offset < 0) return false;
    u->at = from + offset;
    return true;
}

static off64_t old_tell(void *data) { return ((Unpacker *) data)->at; }

static void old_close(void *data) { (void) data; }

static bool open_old(Unpacker *u) {
    u->old_stream = ar_open_stream(u, old_close, old_read, old_seek, old_tell);
    u->old = u->old_stream ? ar_open_rar_archive(u->old_stream) : NULL;
    return u->old != NULL;
}

static bool open_new(Unpacker *u) {
    u->archive = archive_read_new();
    if (!u->archive) return false;
    archive_read_support_format_rar5(u->archive);
    archive_read_set_seek_callback(u->archive, on_seek);
    return archive_read_open(u->archive, u, NULL, on_read, NULL) == ARCHIVE_OK;
}

static const char *DAMAGED = "The RAR file is damaged";

static void release(JNIEnv *env, Unpacker *u) {
    u->env = env;
    if (u->archive) archive_read_free(u->archive);
    if (u->old) ar_close_archive(u->old);
    if (u->old_stream) ar_close(u->old_stream);
    if (u->buffer) (*env)->DeleteGlobalRef(env, u->buffer);
    if (u->input) (*env)->DeleteGlobalRef(env, u->input);
    free(u);
}

JNIEXPORT jlong JNICALL Java_snd_komelia_rar_RarNative_open(JNIEnv *env, jobject self, jobject input, jboolean old) {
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
    if (!u->input) {
        throw_io(env, "Not enough memory to unpack the RAR file");
        release(env, u);
        return 0;
    }
    if (old ? !open_old(u) : !open_new(u)) {
        throw_io(env, u->archive ? archive_error_string(u->archive) : NULL);
        release(env, u);
        return 0;
    }
    return (jlong) (intptr_t) u;
}

JNIEXPORT jboolean JNICALL Java_snd_komelia_rar_RarNative_next(JNIEnv *env, jobject self, jlong handle) {
    (void) self;
    Unpacker *u = (Unpacker *) (intptr_t) handle;
    u->env = env;
    if (u->old) {
        // what it read ahead of one file it takes for the beginning of the next, when that goes on from it (solid). There
        // is something left where a file was filled up to be encrypted, see UnlockedRar.kt
        ((ar_archive_rar *) u->old)->uncomp.br.available = 0;
        bool found = ar_parse_entry(u->old);
        u->old_left = found ? ar_entry_get_size(u->old) : 0;
        if ((*env)->ExceptionCheck(env)) return JNI_FALSE;
        if (!found && !ar_at_eof(u->old)) throw_io(env, DAMAGED);
        return found ? JNI_TRUE : JNI_FALSE;
    }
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
    la_ssize_t count;
    if (u->old) {
        size_t some = u->old_left < (size_t) size ? u->old_left : (size_t) size;
        // false also when the file is complete but its checksum is another
        count = some == 0 || ar_entry_uncompress(u->old, bytes, some) ? (la_ssize_t) some : -1;
        u->old_left = count < 0 ? 0 : u->old_left - some;
    } else {
        count = archive_read_data(u->archive, bytes, size);
    }
    if (count < 0) {
        (*env)->ReleaseByteArrayElements(env, into, bytes, JNI_ABORT);
        throw_io(env, u->old ? DAMAGED : archive_error_string(u->archive));
        return -1;
    }
    (*env)->ReleaseByteArrayElements(env, into, bytes, 0);
    return count == 0 ? -1 : (jint) count;
}

JNIEXPORT void JNICALL Java_snd_komelia_rar_RarNative_close(JNIEnv *env, jobject self, jlong handle) {
    (void) self;
    if (handle) release(env, (Unpacker *) (intptr_t) handle);
}
