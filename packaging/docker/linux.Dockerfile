# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
# Builds the Linux packages (packaging/build-linux.sh runs it). Debian 12, so the packages need no newer glibc than
# 2.36. Every download is pinned and checked against its checksum. The Android SDK is here because Gradle configures
# the Android modules even for the desktop app.
FROM debian:bookworm-20251208

ENV DEBIAN_FRONTEND=noninteractive
RUN apt-get update && apt-get install -y --no-install-recommends \
        ca-certificates curl git unzip xz-utils file cmake ninja-build gcc g++ libc6-dev \
        rpm fakeroot binutils dpkg-dev squashfs-tools desktop-file-utils appstream \
        libgl1 libfontconfig1 libx11-6 libxext6 libxrender1 libxtst6 libxi6 libwebkit2gtk-4.1-0 libgomp1 \
    && rm -rf /var/lib/apt/lists/*

# JDK 21 (Eclipse Temurin)
ARG JDK_URL=https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/OpenJDK21U-jdk_x64_linux_hotspot_21.0.13.1_2.tar.gz
ARG JDK_SHA256=bb8a93f9ae6e7a693b2b721e85dbeff26ae1a77447985a8d7afcdd9c7cf6222e
RUN curl -fsSL -o /tmp/jdk.tar.gz "$JDK_URL" \
    && echo "$JDK_SHA256  /tmp/jdk.tar.gz" | sha256sum -c - \
    && mkdir /opt/jdk && tar -xzf /tmp/jdk.tar.gz -C /opt/jdk --strip-components=1 && rm /tmp/jdk.tar.gz

# Node.js, for the EPUB readers (the version cmake/linux-x86_64.Dockerfile uses)
ARG NODE_URL=https://nodejs.org/dist/v24.8.0/node-v24.8.0-linux-x64.tar.gz
ARG NODE_SHA256=daf68404b478b4c3616666580d02500a24148c0f439e4d0134d65ce70e90e655
RUN curl -fsSL -o /tmp/node.tar.gz "$NODE_URL" \
    && echo "$NODE_SHA256  /tmp/node.tar.gz" | sha256sum -c - \
    && tar -xzf /tmp/node.tar.gz -C /usr/local --strip-components=1 && rm /tmp/node.tar.gz

# Android SDK command-line tools, platform 37, build-tools 37 (as .gitea/ci/Dockerfile)
ENV ANDROID_HOME=/opt/android-sdk
ARG TOOLS_URL=https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip
ARG TOOLS_SHA256=7ec965280a073311c339e571cd5de778b9975026cfcbe79f2b1cdcb1e15317ee
RUN curl -fsSL -o /tmp/tools.zip "$TOOLS_URL" \
    && echo "$TOOLS_SHA256  /tmp/tools.zip" | sha256sum -c - \
    && mkdir -p $ANDROID_HOME/cmdline-tools && unzip -q /tmp/tools.zip -d $ANDROID_HOME/cmdline-tools \
    && mv $ANDROID_HOME/cmdline-tools/cmdline-tools $ANDROID_HOME/cmdline-tools/latest && rm /tmp/tools.zip \
    && export JAVA_HOME=/opt/jdk \
    && yes | $ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager --licenses > /dev/null \
    && $ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager "platforms;android-37.0" "build-tools;37.0.0" > /dev/null \
    && rm -rf /root/.android/cache

# appimagetool, unpacked: containers have no FUSE to run an AppImage
ARG APPIMAGETOOL_URL=https://github.com/AppImage/appimagetool/releases/download/1.9.1/appimagetool-x86_64.AppImage
ARG APPIMAGETOOL_SHA256=ed4ce84f0d9caff66f50bcca6ff6f35aae54ce8135408b3fa33abfc3cb384eb0
RUN curl -fsSL -o /tmp/appimagetool "$APPIMAGETOOL_URL" \
    && echo "$APPIMAGETOOL_SHA256  /tmp/appimagetool" | sha256sum -c - \
    && chmod +x /tmp/appimagetool && cd /opt && /tmp/appimagetool --appimage-extract > /dev/null \
    && mv /opt/squashfs-root /opt/appimagetool && rm /tmp/appimagetool

ENV JAVA_HOME=/opt/jdk PATH=/opt/jdk/bin:$PATH APPIMAGETOOL=/opt/appimagetool/AppRun
WORKDIR /src
