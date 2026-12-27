# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
# CI image for the Gitea Actions workflow (.gitea/workflows/android-debug.yml): everything needed to build the
# Android app - JDK 21, Node (EPUB reader bundles), the Android SDK (platform 37, build-tools 37), what the CBR library
# is built with, zstd (unpacks the runner's cache much quicker than gzip) - so jobs start without downloading toolchains.
# Build and push (another number for every change, as jobs keep using an image they already have):
#   docker build -t <gitea-host>/<owner>/komelia-ci:2 .gitea/ci
#   docker push <gitea-host>/<owner>/komelia-ci:2
# and set the repository variable CI_IMAGE to that name (the workflow reads it).
FROM ubuntu:24.04

ENV DEBIAN_FRONTEND=noninteractive \
    ANDROID_HOME=/opt/android-sdk \
    ANDROID_SDK_ROOT=/opt/android-sdk \
    JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
ENV PATH=$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH

RUN apt-get update && apt-get install -y --no-install-recommends \
        openjdk-21-jdk-headless git curl unzip zip ca-certificates xz-utils \
        libgl1 libfontconfig1 \
        zstd cmake ninja-build gcc libc6-dev \
    && curl -fsSL https://deb.nodesource.com/setup_22.x | bash - \
    && apt-get install -y --no-install-recommends nodejs \
    && rm -rf /var/lib/apt/lists/*

ARG CMDLINE_TOOLS=13114758
RUN mkdir -p $ANDROID_HOME/cmdline-tools \
    && curl -fsSL -o /tmp/tools.zip https://dl.google.com/android/repository/commandlinetools-linux-${CMDLINE_TOOLS}_latest.zip \
    && unzip -q /tmp/tools.zip -d $ANDROID_HOME/cmdline-tools \
    && mv $ANDROID_HOME/cmdline-tools/cmdline-tools $ANDROID_HOME/cmdline-tools/latest \
    && rm /tmp/tools.zip \
    && yes | sdkmanager --licenses > /dev/null \
    && sdkmanager "platform-tools" "platforms;android-37.0" "build-tools;37.0.0" \
    && rm -rf /root/.android/cache

WORKDIR /workspace
