// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
#include "vips_common_jni.h"
#include <stdint.h>

void komelia_throw_jvm_vips_exception_message(
    JNIEnv *env,
    const char *message
) {
    (*env)->ThrowNew(env, (*env)->FindClass(env, "snd/komelia/image/VipsException"), message);
}
void komelia_throw_jvm_vips_exception(JNIEnv *env) {
    komelia_throw_jvm_vips_exception_message(env, vips_error_buffer());
    vips_error_clear();
}

jobject get_jvm_enum_type(
    JNIEnv *env,
    VipsImage *image
) {
    VipsInterpretation interpretation = vips_image_get_interpretation(image);
    char *enum_field_name;
    switch (interpretation) {
    case VIPS_INTERPRETATION_B_W:
        enum_field_name = "GRAYSCALE_8";
        break;
    case VIPS_INTERPRETATION_sRGB:
        enum_field_name = "RGBA_8888";
        break;
    case VIPS_INTERPRETATION_HISTOGRAM:
        enum_field_name = "HISTOGRAM";
        break;
    default:
        komelia_throw_jvm_vips_exception_message(env, "unsupported vips interpretation");
        return nullptr;
    }

    jclass enum_class = (*env)->FindClass(env, "snd/komelia/image/ImageFormat");
    jfieldID enum_field =
        (*env)
            ->GetStaticFieldID(env, enum_class, enum_field_name, "Lsnd/komelia/image/ImageFormat;");
    return (*env)->GetStaticObjectField(env, enum_class, enum_field);
}

// fork (24 Dec): goes by what the picture has become, not by what it was read as. CMYK and 16-bit pages got no alpha
// channel after they were turned into sRGB: three bytes for a pixel that was handed on as four, and the desktop app,
// drawing it, read past its end and was gone
int transform_to_supported_format(
    JNIEnv *env,
    VipsImage *in,
    VipsImage **transformed
) {
    VipsInterpretation interpretation = vips_image_get_interpretation(in);
    if (interpretation == VIPS_INTERPRETATION_HISTOGRAM)
        return 0;

    VipsImage *current = in;
    g_object_ref(current);

    // convert to sRGB if not grayscale or if grayscale with alpha
    bool is_grayscale = interpretation == VIPS_INTERPRETATION_B_W && vips_image_get_bands(in) == 1;
    if (!is_grayscale && interpretation != VIPS_INTERPRETATION_sRGB) {
        VipsImage *srgb = nullptr;
        if (vips_colourspace(current, &srgb, VIPS_INTERPRETATION_sRGB, nullptr)) {
            komelia_throw_jvm_vips_exception(env);
            g_object_unref(current);
            return -1;
        }
        g_object_unref(current);
        current = srgb;
    }

    // one byte per channel
    if (vips_image_get_format(current) != VIPS_FORMAT_UCHAR) {
        VipsImage *bytes = nullptr;
        if (vips_cast_uchar(current, &bytes, nullptr)) {
            komelia_throw_jvm_vips_exception(env);
            g_object_unref(current);
            return -1;
        }
        g_object_unref(current);
        current = bytes;
    }

    // add alpha channel to use 32 bits per pixel
    if (!is_grayscale && vips_image_get_bands(current) == 3) {
        VipsImage *with_alpha = nullptr;
        if (vips_addalpha(current, &with_alpha, nullptr)) {
            komelia_throw_jvm_vips_exception(env);
            g_object_unref(current);
            return -1;
        }
        g_object_unref(current);
        current = with_alpha;
    }

    if (current == in) {
        g_object_unref(current);
    } else {
        *transformed = current;
    }
    return 0;
}

VipsImage *komelia_from_jvm_handle(
    JNIEnv *env,
    jobject jvm_image
) {
    jclass class = (*env)->GetObjectClass(env, jvm_image);
    jfieldID ptr_field = (*env)->GetFieldID(env, class, "_ptr", "J");
    VipsImage *image = (VipsImage *)(*env)->GetLongField(env, jvm_image, ptr_field);

    if (image == nullptr) {
        komelia_throw_jvm_vips_exception_message(env, "image was already closed\n");
        return nullptr;
    }

    return image;
}

jobject komelia_to_jvm_handle(
    JNIEnv *env,
    VipsImage *image,
    const unsigned char *external_source_buffer
) {
    VipsImage *transformed = nullptr;
    int transform_error = transform_to_supported_format(env, image, &transformed);
    if (transform_error) {
        return nullptr;
    }

    // fork (24 Dec): the picture given stays the caller's until all has gone well: freed here first, it was freed again
    // there when a later step failed
    bool is_transformed = transformed != nullptr;
    if (!is_transformed) {
        transformed = image;
    }

    jclass jvm_vips_class = (*env)->FindClass(env, "snd/komelia/image/VipsImage");
    jmethodID constructor = (*env)->GetMethodID(
        env,
        jvm_vips_class,
        "<init>",
        "(IIIIII[ILsnd/komelia/image/ImageFormat;JJ)V"
    );

    jobject jvm_type_enum = get_jvm_enum_type(env, transformed);
    if (jvm_type_enum == nullptr) {
        if (is_transformed) g_object_unref(transformed);
        return nullptr;
    }

    int height = vips_image_get_height(transformed);
    int width = vips_image_get_width(transformed);
    int bands = vips_image_get_bands(transformed);
    int pages_total = vips_image_get_n_pages(transformed);
    int page_height = vips_image_get_page_height(transformed);
    int pages_loaded = height / page_height;
    GType type = vips_image_get_typeof(transformed, "delay");
    jintArray jvm_delay_array = nullptr;
    if (type == VIPS_TYPE_ARRAY_INT) {
        int *delay = nullptr;
        int size = 0;
        vips_image_get_array_int(transformed, "delay", &delay, &size);
        jvm_delay_array = (*env)->NewIntArray(env, size);
        (*env)->SetIntArrayRegion(env, jvm_delay_array, 0, size, delay);
    }

    jobject jvm_image = (*env)->NewObject(
        env,
        jvm_vips_class,
        constructor,
        width,
        height,
        bands,
        pages_total,
        page_height,
        pages_loaded,
        jvm_delay_array,
        jvm_type_enum,
        (int64_t)external_source_buffer,
        (int64_t)transformed
    );
    if (is_transformed) {
        g_object_unref(jvm_image == nullptr ? transformed : image);
    }
    return jvm_image;
}
