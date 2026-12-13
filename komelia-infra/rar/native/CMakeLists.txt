# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
cmake_minimum_required(VERSION 3.25)
project(komelia_rar C)
set(CMAKE_C_STANDARD 11)

# libarchive for RAR 5 to 7, with nothing else of it and no other library behind it
set(LIBARCHIVE_PATH ${PROJECT_SOURCE_DIR}/../../../third_party/libarchive CACHE PATH "libarchive's source")
set(OFF_HERE
        TEST INSTALL TAR CPIO CAT UNZIP OPENSSL MBEDTLS NETTLE LIBB2 LZ4 LZO LZMA ZSTD ZLIB BZip2 LIBXML2 EXPAT
        WIN32_XMLLITE PCREPOSIX PCRE2POSIX LIBGCC CNG ACL XATTR ICONV)
foreach (name ${OFF_HERE})
    set(ENABLE_${name} OFF CACHE BOOL "" FORCE)
endforeach ()
set(POSIX_REGEX_LIB NONE CACHE STRING "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_C_VISIBILITY_PRESET hidden)
add_compile_options(-ffunction-sections -fdata-sections)
add_subdirectory(${LIBARCHIVE_PATH} libarchive EXCLUDE_FROM_ALL)

# unarr for RAR 1.5 to 4: unlike libarchive it knows solid ones, and how RAR packed before 2.9
set(UNARR_PATH ${PROJECT_SOURCE_DIR}/../../../third_party/unarr CACHE PATH "unarr's source")
foreach (name ENABLE_7Z USE_SYSTEM_BZ2 USE_SYSTEM_LZMA USE_SYSTEM_ZLIB)
    set(${name} OFF CACHE BOOL "" FORCE)
endforeach ()
add_subdirectory(${UNARR_PATH} unarr EXCLUDE_FROM_ALL)

if (ANDROID)
    find_package(JNI REQUIRED)
else ()
    find_package(JNI REQUIRED COMPONENTS JVM)
endif ()

add_library(komelia_rar SHARED src/komelia_rar.c)
target_include_directories(komelia_rar PRIVATE ${LIBARCHIVE_PATH}/libarchive ${UNARR_PATH}/common ${JNI_INCLUDE_DIRS})
target_compile_definitions(komelia_rar PRIVATE LIBARCHIVE_STATIC)
target_link_libraries(komelia_rar PRIVATE archive_static unarr)
# only what is used of it, and Android's 16 KB pages
target_link_options(komelia_rar PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL)
if (ANDROID)
    target_link_options(komelia_rar PRIVATE -Wl,-z,max-page-size=16384)
endif ()
if (WIN32)
    set_target_properties(komelia_rar PROPERTIES PREFIX "") # komelia_rar.dll, as Java looks for it
endif ()
install(TARGETS komelia_rar LIBRARY RUNTIME)
